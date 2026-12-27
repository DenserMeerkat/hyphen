package com.denser.hyphen.state

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import com.denser.hyphen.markdown.CodeFenceInfo
import com.denser.hyphen.markdown.CodeFenceUtils
import com.denser.hyphen.markdown.MarkdownProcessor
import com.denser.hyphen.markdown.MarkdownSerializer
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.SpanInputDevice
import com.denser.hyphen.model.SpanInteractionRequest
import com.denser.hyphen.model.SpanTrigger
import com.denser.hyphen.model.StyleSets
import com.denser.hyphen.model.TriggerConfig
import com.denser.hyphen.model.TriggerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Hoisted state for a Hyphen markdown text editor.
 *
 * [HyphenTextState] is the single source of truth for all editor content. It holds the raw
 * plain text (stripped of Markdown syntax), the list of active [MarkupStyleRange] spans that
 * describe formatting, pending typing overrides, and the full undo/redo history.
 *
 * Markdown syntax entered by the user is processed by [MarkdownProcessor] and immediately
 * converted into spans — the [text] property therefore always contains clean, undecorated
 * content. Call [toMarkdown] or collect [markdownFlow] to serialize the current state back
 * to a Markdown string.
 *
 * **Typical usage**
 * ```kotlin
 * val state = rememberHyphenTextState()
 *
 * HyphenBasicTextEditor(state = state)
 *
 * // Bold the selected range from a toolbar button
 * Button(onClick = { state.toggleStyle(MarkupStyle.Bold) }) {
 * Text("B")
 * }
 *
 * // Read the result
 * val markdown = state.toMarkdown()
 * ```
 *
 * **Initializing with Markdown**
 *
 * Pass a Markdown string to the constructor and it will be parsed on creation. You can also
 * update the content programmatically later using [setMarkdown]:
 * ```kotlin
 * val state = rememberHyphenTextState("**Hello**, _world_!")
 * // state.text == "Hello, world!"
 * // state.spans contains Bold(0..5) and Italic(7..12)
 * ```
 *
 * @param initialText Plain text or Markdown string used to seed the editor on creation.
 *   Markdown syntax is parsed immediately — [text] will contain the clean result.
 * @param initialTriggerConfigs Optional list of [TriggerConfig] triggers (like `@` or `#`) to configure
 *   and parse mentions in the [initialText] on creation. Defaults to an empty list.
 */
class HyphenTextState(
    initialText: String = "",
    initialTriggerConfigs: List<TriggerConfig> = emptyList(),
) {
    /**
     * The underlying [TextFieldState] driving the Compose text field.
     *
     * Exposed for integration with [androidx.compose.foundation.text.BasicTextField] and Material3 decorators. Prefer the
     * higher-level API ([text], [selection], [toggleStyle], etc.) for all formatting
     * operations — mutating [textFieldState] directly bypasses span tracking and undo history.
     */
    val textFieldState = TextFieldState()

    /** The current plain text content of the editor, with all Markdown syntax stripped. */
    val text: String
        get() {
            val raw = textFieldState.text.toString()
            return if (raw.indexOf('\u00A0') == -1) raw else raw.replace('\u00A0', ' ')
        }

    /** The current cursor position or selected range within [text]. */
    val selection: TextRange get() = textFieldState.selection

    internal val _spans = mutableStateListOf<MarkupStyleRange>()
    internal var spansVersion by mutableIntStateOf(0)
        private set

    /**
     * The active list of [MarkupStyleRange] entries describing all inline and block
     * formatting applied to [text]. Observed as Compose snapshot state — any composable
     * reading this list will recompose when spans change.
     */
    val spans: List<MarkupStyleRange> get() = _spans

    /**
     * Transient formatting intent for the next typed character(s).
     *
     * When the cursor is collapsed (no selection) and the user toggles a style, that intent
     * is stored here rather than creating a zero-length span. The override is applied to the
     * next inserted characters and then cleared. A `true` value means the style will be
     * applied; `false` means it will be suppressed even if the cursor sits inside an existing
     * span of that style.
     */
    var pendingOverrides by mutableStateOf(mapOf<MarkupStyle, Boolean>())
        private set

    /** `true` if there is at least one state in the undo stack. */
    val canUndo: Boolean get() = historyManager.canUndo

    /** `true` if there is at least one state in the redo stack. */
    val canRedo: Boolean get() = historyManager.canRedo

    /**
     * Enables Hyphen's built-in undo/redo stack.
     *
     * When set to `false`, the internal stack is cleared and [canUndo] and [canRedo] stay
     * `false`. Use with [onCheckpoint], [onUndo], [onRedo], [snapshot], and [restore] to
     * manage history externally.
     */
    var historyEnabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            if (!value) {
                historyManager.clear()
            }
        }

    /**
     * Called at edit boundaries with the pre-edit [HyphenSnapshot] and a `force` flag that
     * is `true` for discrete operations (first change, word boundary, paste, formatting
     * toggles, checkbox/code-block/rule edits) and `false` for continuous typing.
     *
     * Always store the passed `snapshot` parameter rather than calling [snapshot] or
     * [toMarkdown] inside this callback, because some operations emit `snapshot` after
     * mutating the buffer. Hosts should also deduplicate consecutive equal snapshots
     * (for example, plain Enter can emit twice).
     */
    var onCheckpoint: ((snapshot: HyphenSnapshot, force: Boolean) -> Unit)? = null

    /**
     * When non-null, intercepts [undo] (including hardware `Ctrl+Z` / `Cmd+Z`) instead of
     * using the internal history stack.
     */
    var onUndo: (() -> Unit)? = null

    /**
     * When non-null, intercepts [redo] (including hardware `Ctrl+Y` / `Cmd+Shift+Z` /
     * `Ctrl+Shift+Z`) instead of using the internal history stack.
     */
    var onRedo: (() -> Unit)? = null

    private val historyManager = HistoryManager()
    private val selectionManager = SelectionManager()
    private var hasEmittedCheckpoint = false
    private var isUndoingOrRedoing = false
    private var lastCursorPosition = 0
    private var _cachedMarkdown: String? = null

    /**
     * The link span currently being edited in a dialog.
     */
    var activeLinkForEditing by mutableStateOf<MarkupStyleRange?>(null)
        private set

    var activeSpanInteraction by mutableStateOf<SpanInteractionRequest?>(null)
        private set

    /**
     * Configuration for triggers like @, #, etc.
     */
    var triggerConfigs by mutableStateOf<List<TriggerConfig>>(initialTriggerConfigs)

    /**
     * Current active trigger state (e.g., if user is currently typing after an '@').
     */
    var activeTrigger by mutableStateOf<TriggerState?>(null)
        private set

    /**
     * The index of the currently selected suggestion in the autocomplete menu.
     * Custom suggestion menus should read this to highlight the active item.
     */
    var suggestionSelectedIndex by mutableStateOf(0)

    /**
     * The total number of suggestions currently available in the autocomplete menu.
     * Custom suggestion menus MUST set this value so the editor can clamp keyboard
     * navigation (Up/Down arrows) to the available range.
     */
    var suggestionCount by mutableStateOf(0)

    /**
     * Set to `true` by the editor when the user presses Enter while a trigger popup is active.
     * Custom suggestion menus should watch this property and call [completeMention] or
     * perform their own completion logic when it becomes `true`.
     */
    var suggestionSelectionRequested by mutableStateOf(false)

    internal fun updateActiveTrigger(trigger: TriggerState?) {
        activeTrigger = trigger
        suggestionSelectedIndex = 0
    }

    /**
     * Completes an active trigger by replacing the trigger text with a formatted mention span.
     *
     * @param id The unique identifier for the mentioned entity.
     * @param display The text to show in the editor.
     * @param triggerEnd Optional closing marker to append if it's not already present in [display].
     * @param trigger The specific [TriggerState] to complete. If null, falls back to [activeTrigger].
     */
    fun completeMention(id: String, display: String, triggerEnd: String? = null, trigger: TriggerState? = null) {
        val active = trigger ?: activeTrigger ?: return
        val scheme = active.config.scheme
        val start = active.startIndex
        val end = (active.startIndex + active.config.trigger.length + active.query.length).coerceAtMost(text.length)
        
        val prefix = active.config.trigger
        val endMarker = triggerEnd ?: active.config.endTrigger ?: ""

        var finalDisplay = if (!display.startsWith(prefix)) "$prefix$display" else display

        if (endMarker.isNotEmpty() && !finalDisplay.endsWith(endMarker)) {
            finalDisplay = "$finalDisplay$endMarker"
        }

        val trailingSpace = if (active.config.addSpaceOnCompletion) {
            val isAtLineEnd = end == text.length || (end < text.length && text[end] == '\n')
            if (isAtLineEnd) "\u00A0" else " "
        } else ""
        val actualDisplay = "$finalDisplay$trailingSpace"
        
        saveSnapshot(force = true)
        
        textFieldState.edit {
            replace(start, end, actualDisplay)
            selection = TextRange(start + actualDisplay.length)
        }
        
        val lengthDiff = actualDisplay.length - (end - start)
        val shiftedSpans = SpanManager.shiftSpans(_spans, start, lengthDiff)
        
        val newMentionStyle = MarkupStyle.Mention(id, finalDisplay, scheme)
        val newSpan = MarkupStyleRange(newMentionStyle, start, start + finalDisplay.length)
        
        val updated = shiftedSpans.toMutableList()
        updated.removeAll { 
            it.style is MarkupStyle.Mention && it.style.id.isEmpty() &&
            (it.start == start || it.start == start + lengthDiff)
        }
        updated.add(newSpan)
        
        replaceSpans(SpanManager.consolidateSpans(updated))
        
        updateActiveTrigger(null)

        textFieldState.edit {
            selection = TextRange(start + actualDisplay.length)
        }
    }

    /**
     * Clears the currently active trigger state, dismissing any suggestions or popups.
     */
    fun dismissActiveTrigger() {
        updateActiveTrigger(null)
    }

    /**
     * Programmatically activates a trigger at the current cursor position.
     * 
     * @param config The [TriggerConfig] to activate.
     * @param query The initial query string.
     */
    fun activateTrigger(config: TriggerConfig, query: String = "") {
        val cursor = selection.start
        updateActiveTrigger(TriggerState(config, cursor, query))
    }

    /**
     * Programmatically inserts text at the current cursor position, shifting spans and
     * triggering markdown processing / active triggers as if the text was typed by the user.
     *
     * @param value The text to insert.
     */
    fun insertText(value: String) {
        saveSnapshot(force = true)
        val (selStart, selEnd) = resolvedSelection()
        
        textFieldState.edit {
            replace(selStart, selEnd, value)
            this.selection = TextRange(selStart + value.length)

            processInput(this)
        }
    }

    /**
     * Programmatically inserts a formatted mention at the current cursor position.
     *
     * @param display The text to display in the editor (e.g. "@John Doe").
     * @param scheme The mention scheme (e.g. "user").
     * @param id The unique identifier for the mention (e.g. "123").
     */
    fun insertMention(display: String, scheme: String, id: String) {
        saveSnapshot(force = true)
        val (selStart, selEnd) = resolvedSelection()

        textFieldState.edit {
            replace(selStart, selEnd, display)
            this.selection = TextRange(selStart + display.length)
        }

        val withoutDeleted = SpanManager.spliceRange(_spans, selStart, selEnd, display.length)
        val mentionSpan = MarkupStyleRange(
            style = MarkupStyle.Mention(id = id, display = display, scheme = scheme),
            start = selStart,
            end = selStart + display.length
        )
        replaceSpans(SpanManager.consolidateSpans(withoutDeleted + mentionSpan))
        updateActiveTrigger(null)
        clearPendingOverrides()
        selectionManager.clear()
    }

    /**
     * Whether the text field currently has input focus.
     *
     * Kept in sync by [com.denser.hyphen.ui.HyphenBasicTextEditor] via `onFocusChanged`. Used by [SelectionManager]
     * to decide whether to fall back to the last valid selection when a toolbar button is
     * tapped — tapping a button causes the field to lose focus before the click is processed,
     * which would otherwise collapse the selection to zero.
     */
    var isFocused: Boolean
        get() = selectionManager.isFocused
        set(value) {
            selectionManager.isFocused = value
        }

    init {
        val normalizedInitial = normalizeLineEndings(initialText)
        val markdownResult = MarkdownProcessor.process(normalizedInitial, 0, triggerConfigs)
        if (markdownResult != null) {
            textFieldState.edit {
                replace(0, length, markdownResult.cleanText)
            }
            _spans.addAll(SpanManager.consolidateSpans(markdownResult.newSpans))
        } else {
            textFieldState.setTextAndPlaceCursorAtEnd(normalizedInitial)
        }
    }

    // -------------------------------------------------------------------------
    // Selection
    // -------------------------------------------------------------------------

    /**
     * Notifies the state that the text field's selection has changed.
     *
     * [com.denser.hyphen.ui.HyphenBasicTextEditor] calls this automatically via a `LaunchedEffect`. Non-collapsed
     * selections are remembered so that toolbar operations (which cause the field to lose
     * focus) still act on the correct range. Collapsed cursor movements clear the remembered
     * selection so stale ranges do not persist across unrelated actions.
     *
     * @param newSelection The latest selection reported by the text field.
     */
    fun updateSelection(newSelection: TextRange) {
        selectionManager.onSelectionChanged(newSelection)
        
        val trigger = activeTrigger
        if (trigger != null && isFocused) {
            val cursor = newSelection.start
            val maxQueryLength = trigger.config.trigger.length + trigger.query.length + 1
            if (cursor < trigger.startIndex || cursor > trigger.startIndex + maxQueryLength) {
                updateActiveTrigger(null)
            }
        }

        if (newSelection.collapsed) {
            val cursor = newSelection.start
            val mention = _spans.find { it.style is MarkupStyle.Mention && it.style.id.isNotEmpty() && cursor > it.start && cursor < it.end }
            if (mention != null) {
                val snapTarget = if (lastCursorPosition >= mention.end) {
                    mention.start
                } else if (lastCursorPosition <= mention.start) {
                    mention.end
                } else {
                    if (cursor - mention.start < mention.end - cursor) mention.start else mention.end
                }

                textFieldState.edit {
                    selection = TextRange(snapTarget)
                }
                lastCursorPosition = snapTarget
                return
            }
        } else {
            val selMin = minOf(newSelection.start, newSelection.end)
            val selMax = maxOf(newSelection.start, newSelection.end)

            var expandedMin = selMin
            var expandedMax = selMax

            _spans.filter { it.style is MarkupStyle.Mention && it.style.id.isNotEmpty() }.forEach { mention ->
                if (expandedMin > mention.start && expandedMin < mention.end) {
                    expandedMin = mention.start
                }
                if (expandedMax > mention.start && expandedMax < mention.end) {
                    expandedMax = mention.end
                }
            }

            if (expandedMin != selMin || expandedMax != selMax) {
                val finalSel = if (newSelection.start <= newSelection.end) {
                    TextRange(expandedMin, expandedMax)
                } else {
                    TextRange(expandedMax, expandedMin)
                }
                textFieldState.edit {
                    selection = TextRange(finalSel.start.coerceIn(0, length), finalSel.end.coerceIn(0, length))
                }
                return
            }
        }

        lastCursorPosition = newSelection.start
    }

    private fun resolvedSelection(): Pair<Int, Int> =
        selectionManager.resolve(selection, textFieldState.text.length)

    // -------------------------------------------------------------------------
    // Input processing
    // -------------------------------------------------------------------------

    /**
     * Processes a raw text change from the input pipeline and keeps spans, cursor position,
     * and undo history consistent.
     *
     * Called from the `inputTransformation` of [com.denser.hyphen.ui.HyphenBasicTextEditor] on every keystroke,
     * paste, or programmatic edit. Responsibilities:
     * - Detects completed Markdown syntax and converts it to spans via [MarkdownProcessor].
     * - Shifts existing spans to account for insertions and deletions.
     * - Applies or suppresses styles for newly inserted characters based on [pendingOverrides].
     * - Saves undo snapshots at word boundaries, after pastes, and after Markdown conversions.
     *
     * Direct callers outside of the editor input pipeline do not normally need to invoke this.
     *
     * @param buffer The mutable buffer provided by the input transformation, representing
     *   the text state after the user's latest edit.
     */
    @OptIn(ExperimentalFoundationApi::class)
    fun processInput(buffer: TextFieldBuffer) {
        if (isUndoingOrRedoing) return

        val previousText: CharSequence = textFieldState.text
        var newText: CharSequence = buffer.asCharSequence()

        var rawLengthDifference = newText.length - previousText.length
        var cursorPosition = buffer.selection.start
        var changeOrigin = SpanManager.resolveChangeOrigin(
            cursorPosition,
            rawLengthDifference,
            previousText.length
        )

        val isNewlineInsertion = if (rawLengthDifference > 0) {
            val start = (cursorPosition - rawLengthDifference).coerceAtLeast(0)
            containsChar(newText, '\n', start, cursorPosition.coerceAtMost(newText.length))
        } else false

        val insertedChar = if (rawLengthDifference == 1 && cursorPosition > 0) newText[cursorPosition - 1] else null
        val isSpaceInsertion = !isNewlineInsertion && cursorPosition > 0 && newText[cursorPosition - 1] == ' '
        val isLikelyComposing = insertedChar != null && insertedChar.code > 0x7F

        val scanStart: Int
        val scanEnd: Int
        if (kotlin.math.abs(rawLengthDifference) > 1) {
            val editStart = if (rawLengthDifference > 0) cursorPosition - rawLengthDifference else cursorPosition
            scanStart = newText.lastIndexOf('\n', (editStart - 1).coerceAtLeast(0)).let { if (it == -1) 0 else it + 1 }
            val editEnd = if (rawLengthDifference > 0) cursorPosition else cursorPosition - rawLengthDifference
            scanEnd = newText.indexOf('\n', editEnd.coerceAtMost(newText.length)).let { if (it == -1) newText.length else it }
        } else {
            scanStart = newText.lastIndexOf('\n', (cursorPosition - 1).coerceAtLeast(0)).let { if (it == -1) 0 else it + 1 }
            scanEnd = newText.indexOf('\n', cursorPosition).let { if (it == -1) newText.length else it }
        }

        var modified = false
        val savedSelection = buffer.selection
        if (!isSpaceInsertion) {
            val safeScanEnd = scanEnd.coerceAtMost(newText.length)
            for (i in safeScanEnd - 1 downTo scanStart) {
                val ch = newText[i]
                if (ch == '\u00A0') {
                    val isStillAtLineEnd = i + 1 == newText.length || newText[i + 1] == '\n'
                    if (!isStillAtLineEnd) {
                        buffer.replace(i, i + 1, " ")
                        modified = true
                    }
                } else if (ch == ' ' && isNewlineInsertion) {
                    val isAtLineEnd = i + 1 == newText.length || newText[i + 1] == '\n'
                    if (isAtLineEnd) {
                        buffer.replace(i, i + 1, "\u00A0")
                        modified = true
                    }
                }
            }
        }

        if (buffer.asCharSequence().indexOf('\r') != -1) {
            val cleanedText = normalizeLineEndings(buffer.asCharSequence().toString())
            buffer.replace(0, buffer.length, cleanedText)
            modified = true
        }

        if (modified) {
            buffer.selection = savedSelection.let { sel ->
                TextRange(
                    sel.start.coerceIn(0, buffer.length),
                    sel.end.coerceIn(0, buffer.length)
                )
            }
            newText = buffer.asCharSequence()
            rawLengthDifference = newText.length - previousText.length
            cursorPosition = buffer.selection.start
            changeOrigin = SpanManager.resolveChangeOrigin(
                cursorPosition,
                rawLengthDifference,
                previousText.length
            )
        }

        if (rawLengthDifference < 0 && !charsEqual(previousText, newText)) {
            val deleteStart = changeOrigin
            val deleteEnd = changeOrigin - rawLengthDifference

            var modifiedMention: MarkupStyleRange? = null
            for (i in _spans.indices) {
                val span = _spans[i]
                val style = span.style
                if (style is MarkupStyle.Mention && style.id.isNotEmpty()) {
                    if (deleteStart <= span.start && deleteEnd >= span.end) continue
                    if (deleteStart < span.end && deleteEnd > span.start) {
                        modifiedMention = span
                        break
                    }
                }
            }
            if (modifiedMention != null && !isLikelyComposing) {
                val effectiveStart = minOf(deleteStart, modifiedMention.start)
                val effectiveEnd = maxOf(deleteEnd, modifiedMention.end)
                buffer.revertAllChanges()
                buffer.replace(effectiveStart, effectiveEnd, "")
                buffer.selection = TextRange(effectiveStart)

                newText = buffer.asCharSequence()
                rawLengthDifference = newText.length - previousText.length
                cursorPosition = buffer.selection.start
                changeOrigin = SpanManager.resolveChangeOrigin(
                    cursorPosition,
                    rawLengthDifference,
                    previousText.length
                )
            }
        }

        if (charsEqual(previousText, newText)) {
            if (selection != buffer.selection && isFocused) {
                clearPendingOverrides()
            }
            return
        }

        _cachedMarkdown = null

        val isPasting = rawLengthDifference > 1 || rawLengthDifference < -1
        val isWordBoundary = isNewlineInsertion || when {
            rawLengthDifference > 0 -> {
                val editStart = (cursorPosition - rawLengthDifference).coerceAtLeast(0)
                val editEnd = cursorPosition.coerceIn(editStart, newText.length)
                (editStart until editEnd).any { newText[it].isWhitespace() || newText[it] == '\u00A0' }
            }
            rawLengthDifference < 0 -> {
                val deleteEnd = (changeOrigin - rawLengthDifference).coerceAtMost(previousText.length)
                (changeOrigin until deleteEnd).any {
                    val ch = previousText[it]
                    ch.isWhitespace() || ch == '\u00A0' || ch == '\n'
                }
            }
            else -> newText.getOrNull(cursorPosition - 1)?.let {
                it.isWhitespace() || it == '\u00A0' || it == '\n'
            } == true
        }

        val isFirstChange = if (historyEnabled) !canUndo else !hasEmittedCheckpoint
        saveSnapshot(force = isFirstChange || isPasting || isWordBoundary)

        val deletedNewlines = when {
            !selection.collapsed -> {
                val selStart = minOf(selection.start, selection.end).coerceIn(0, previousText.length)
                val selEnd = maxOf(selection.start, selection.end).coerceIn(selStart, previousText.length)
                containsChar(previousText, '\n', selStart, selEnd)
            }
            rawLengthDifference < 0 -> {
                val deleteEnd = (changeOrigin - rawLengthDifference).coerceAtMost(previousText.length)
                containsChar(previousText, '\n', changeOrigin, deleteEnd)
            }
            else -> false
        }

        updateActiveTrigger(buffer, changeOrigin, rawLengthDifference)

        var safeSpans = _spans.toList()
        if (rawLengthDifference < 0) {
            val deleteEnd = changeOrigin - rawLengthDifference
            safeSpans = safeSpans.filterNot { span ->
                span.start >= changeOrigin && span.end <= deleteEnd
            }
        }

        if (!isPasting) {
            val editEndPrev = if (rawLengthDifference < 0) changeOrigin - rawLengthDifference else changeOrigin
            val fenceIdx = safeSpans.indexOfFirst { span ->
                span.style is MarkupStyle.Passthrough &&
                    span.start <= editEndPrev &&
                    span.end >= changeOrigin &&
                    SmartParseRange.isEditStrictlyInsideCodeFenceBody(
                        span = span,
                        previousText = previousText,
                        newText = newText,
                        changeOrigin = changeOrigin,
                        rawLengthDifference = rawLengthDifference,
                    )
            }
            if (fenceIdx != -1) {
                val fence = safeSpans[fenceIdx]
                val shifted = SpanManager.shiftSpans(safeSpans, changeOrigin, rawLengthDifference)
                val updatedFenceEnd = fence.end + rawLengthDifference
                val updatedRaw = newText.substring(fence.start, updatedFenceEnd.coerceIn(fence.start, newText.length))
                val updatedSpans = shifted.map { span ->
                    if (span.style is MarkupStyle.Passthrough && span.start == fence.start) {
                        span.copy(style = MarkupStyle.Passthrough(updatedRaw), end = updatedFenceEnd)
                    } else span
                }
                replaceSpans(updatedSpans)
                return
            }
        }


        if (isNewlineInsertion) {
            pendingOverrides = pendingOverrides.filterKeys { it !in StyleSets.allHeadings }
        }

        val activeInlineStyles = collectActiveInlineStyles(isNewlineInsertion)

        val parseRange: IntRange? = SmartParseRange.compute(
            previousText = previousText,
            newText = newText,
            changeOrigin = changeOrigin,
            cursorPosition = cursorPosition,
            rawLengthDifference = rawLengthDifference,
            isPasting = isPasting,
            isNewlineInsertion = isNewlineInsertion,
            deletedNewlines = deletedNewlines,
            safeSpans = safeSpans,
        )

        val otherLineBlockSpans = parseRange?.let { range ->
            val rangeEnd = if (range.isEmpty()) range.first else range.last + 1
            safeSpans.filter { span ->
                BlockStyleManager.isBlockStyle(span.style) && (span.end <= range.first || span.start >= rangeEnd)
            }
        }.orEmpty()

        val markdownResult = MarkdownProcessor.processIncremental(newText, cursorPosition, triggerConfigs, parseRange)
        var updatedSpans: List<MarkupStyleRange>

        if (markdownResult != null) {
            val rangeEnd = if (parseRange != null) {
                if (parseRange.isEmpty()) parseRange.first else parseRange.last + 1
            } else 0
            val cleanLen = markdownResult.cleanLength

            val baseSpansForMerge: List<MarkupStyleRange> = safeSpans.filterNot { span ->
                BlockStyleManager.isBlockStyle(span.style) ||
                    (span.style is MarkupStyle.Passthrough &&
                        (parseRange == null || (span.end > parseRange.first && span.start < rangeEnd)))
            }

            var shiftedToNewText = SpanManager.shiftSpans(baseSpansForMerge, changeOrigin, rawLengthDifference)
            if (rawLengthDifference > 0) {
                val insertEnd = changeOrigin + rawLengthDifference
                shiftedToNewText = SpanManager.applyTypingOverrides(
                    shiftedToNewText,
                    activeInlineStyles,
                    changeOrigin,
                    insertEnd,
                )
            }

            var baseSpans = if (markdownResult.rawDeletions.isNotEmpty()) {
                val deletionMapper = MarkdownProcessor.DeletionMapper(markdownResult.rawDeletions)
                shiftedToNewText.mapNotNull { span ->
                    val mappedStart = deletionMapper.map(span.start, cleanLen)
                    val mappedEnd = deletionMapper.map(span.end, cleanLen)
                    if (mappedStart < mappedEnd) span.copy(start = mappedStart, end = mappedEnd) else null
                }
            } else {
                val parseDelta = cleanLen - newText.length
                val shiftPoint = if (parseRange != null) rangeEnd else changeOrigin
                SpanManager.shiftSpans(shiftedToNewText, shiftPoint, parseDelta)
            }

            val suppressingRanges = markdownResult.newSpans.filter {
                it.style is MarkupStyle.InlineCode || it.style is MarkupStyle.Passthrough
            }
            if (suppressingRanges.isNotEmpty()) {
                baseSpans = SmartParseRange.suppressInlineStylesInRanges(baseSpans, suppressingRanges)
            }

            val inlineBaseSpans = baseSpans.filterNot { BlockStyleManager.isBlockStyle(it.style) }

            val completedMentions = inlineBaseSpans.filter { it.style is MarkupStyle.Mention && it.style.id.isNotEmpty() }

            val filteredNewSpans = markdownResult.newSpans.filterNot { parsedSpan ->
                parsedSpan.style is MarkupStyle.Mention && completedMentions.any { completed ->
                    parsedSpan.start < completed.end && completed.start < parsedSpan.end
                }
            }

            if (markdownResult.rawDeletions.isNotEmpty() ||
                !sliceEquals(buffer.asCharSequence(), markdownResult.replaceStart, markdownResult.replaceEnd, markdownResult.replacementText)
            ) {
                buffer.replace(markdownResult.replaceStart, markdownResult.replaceEnd, markdownResult.replacementText)
            }
            val clampedCursor = markdownResult.newCursorPosition.coerceIn(0, buffer.length)
            if (!buffer.selection.collapsed || buffer.selection.start != clampedCursor) {
                buffer.selection = TextRange(clampedCursor)
            }
            val patchedText = buffer.asCharSequence()

            var finalSpans: List<MarkupStyleRange>
            var updatedTriggerState: TriggerState? = null
            activeTrigger?.let { trigger ->
                val cleanLengthDifference = cleanLen - newText.length
                val shiftedStart = if (trigger.startIndex >= changeOrigin) {
                    trigger.startIndex + cleanLengthDifference
                } else trigger.startIndex

                val safeStart = shiftedStart.coerceIn(0, patchedText.length)
                val safeEnd = markdownResult.newCursorPosition.coerceIn(safeStart, patchedText.length)

                val cleanedBaseSpans = inlineBaseSpans.filterNot { it.style is MarkupStyle.Mention && it.style.id.isEmpty() }

                val parsedMentionAtTrigger = markdownResult.newSpans.any {
                    it.style is MarkupStyle.Mention && it.start == safeStart
                }

                if (parsedMentionAtTrigger) {
                    finalSpans = SpanManager.mergeSpans(cleanedBaseSpans, filteredNewSpans)
                } else {
                    val triggerText = patchedText.substring(safeStart, safeEnd)
                    val triggerSpan = MarkupStyleRange(
                        style = MarkupStyle.Mention(
                            display = triggerText,
                            scheme = trigger.config.scheme,
                            id = ""
                        ),
                        start = safeStart,
                        end = safeEnd
                    )
                    updatedTriggerState = trigger.copy(
                        startIndex = safeStart,
                        query = triggerText.removePrefix(trigger.config.trigger)
                    )
                    finalSpans = SpanManager.mergeSpans(cleanedBaseSpans, filteredNewSpans + triggerSpan).distinct()
                }
            } ?: run {
                val cleanedBaseSpans = inlineBaseSpans.filterNot { it.style is MarkupStyle.Mention && it.style.id.isEmpty() }
                finalSpans = SpanManager.mergeSpans(cleanedBaseSpans, filteredNewSpans)
            }

            if (activeTrigger != null) {
                if (updatedTriggerState != null) {
                    activeTrigger = updatedTriggerState
                } else {
                    updateActiveTrigger(null)
                }
            }

            updatedSpans = finalSpans

            val stylesJustClosed = markdownResult.explicitlyClosedStyles

            if (stylesJustClosed.isNotEmpty()) {
                pendingOverrides = pendingOverrides.toMutableMap().apply {
                    stylesJustClosed.forEach { put(it, false) }
                }
            }
        } else {
            var shifted = SpanManager.shiftSpans(safeSpans, changeOrigin, rawLengthDifference)
            shifted = shifted.filterNot { BlockStyleManager.isBlockStyle(it.style) }

            if (rawLengthDifference > 0) {
                val insertEnd = changeOrigin + rawLengthDifference
                updatedSpans = SpanManager.applyTypingOverrides(
                    shifted,
                    activeInlineStyles,
                    changeOrigin,
                    insertEnd
                )
            } else {
                updatedSpans = shifted
            }

            val inlineShifted = updatedSpans.filterNot { BlockStyleManager.isBlockStyle(it.style) }

            activeTrigger?.let { trigger ->
                val safeStart = trigger.startIndex.coerceIn(0, newText.length)
                val safeEnd = cursorPosition.coerceIn(safeStart, newText.length)
                val triggerSpan = MarkupStyleRange(
                    style = MarkupStyle.Mention(
                        display = newText.substring(safeStart, safeEnd),
                        scheme = trigger.config.scheme,
                        id = ""
                    ),
                    start = safeStart,
                    end = safeEnd
                )

                val cleanedShifted = inlineShifted.filterNot { 
                    it.style is MarkupStyle.Mention && (it.start == trigger.startIndex || it.style.id.isEmpty())
                }
                updatedSpans = (cleanedShifted + triggerSpan).distinct()
            } ?: run {
                updatedSpans = inlineShifted.filterNot { 
                    it.style is MarkupStyle.Mention && it.style.id.isEmpty()
                }
            }
        }

        val lengthChange = buffer.length - previousText.length
        updatedSpans += otherLineBlockSpans.map { span ->
            if (span.start < changeOrigin) span else span.copy(start = span.start + lengthChange, end = span.end + lengthChange)
        }

        val bufferStr = buffer.asCharSequence()
        val finalSpans = updatedSpans.mapNotNull { span ->
            val isHeading = span.style in StyleSets.allHeadings

            if (isHeading) {
                if (span.start >= span.end) return@mapNotNull null

                val safeStart = span.start.coerceIn(0, bufferStr.length)

                val lastNewline = bufferStr.lastIndexOf('\n', (safeStart - 1).coerceAtLeast(0))
                val lineStart = if (lastNewline == -1) 0 else lastNewline + 1

                if (deletedNewlines && safeStart > lineStart) {
                    return@mapNotNull null
                }

                val nextNewline = bufferStr.indexOf('\n', lineStart)
                val lineEnd = if (nextNewline == -1) buffer.length else nextNewline

                if (lineStart >= lineEnd) return@mapNotNull null

                span.copy(start = lineStart, end = lineEnd)
            } else {
                span
            }
        }

        replaceSpans(SpanManager.consolidateSpans(finalSpans))
    }

    // -------------------------------------------------------------------------
    // Style operations
    // -------------------------------------------------------------------------

    /**
     * Toggles a [MarkupStyle] on the current selection, or sets a pending typing override
     * when the cursor is collapsed.
     *
     * - **Inline styles** (Bold, Italic, Underline, etc.): if the entire selection is already
     *   covered by the style, it is removed; otherwise it is added. When there is no selection,
     *   a [pendingOverrides] entry is set so the style applies to the next typed characters.
     * - **Block styles** (BulletList, OrderedList, Blockquote): the appropriate line prefix is
     *   inserted or removed via [BlockStyleManager]. Multiple selected lines are each prefixed
     *   individually.
     *
     * An undo snapshot is saved before every toggle. The remembered selection is cleared
     * after the operation so subsequent actions do not reuse a stale range.
     *
     * @param style The [MarkupStyle] to toggle.
     */
    fun toggleStyle(style: MarkupStyle) {
        if (BlockStyleManager.isBlockStyle(style)) {
            saveSnapshot(force = true)
            applyBlockStyleInternal(style)
        } else {
            val (selStart, selEnd) = if (style in StyleSets.allHeadings) {
                BlockStyleManager.lineStartAt(text, selection.start) to
                    BlockStyleManager.lineEndAt(text, selection.end)
            } else {
                resolvedSelection()
            }
            if (selStart != selEnd) {
                saveSnapshot(force = true)
            }
            applyInlineStyleInternal(style)
        }

        selectionManager.clear()
    }

    /**
     * Toggles the checked/unchecked state of checkboxes.
     * 
     * @param index If provided, toggles the checkbox on the line containing this index. 
     * If null (default), toggles all checkboxes within the current selection.
     */
    fun toggleCheckbox(index: Int? = null) {
        val snapshotBefore = getCurrentSnapshot()
        val (selStart, selEnd) = if (index != null) index to index else resolvedSelection()
        val lineStarts = BlockStyleManager.selectedLineStarts(text, selStart, selEnd, excludeTrailingNewlineBoundary = false)

        var anyToggled = false
        textFieldState.edit {
            lineStarts.reversed().forEach { start ->
                val spansList = _spans.toList()
                val (toggled, newSpans) = BlockStyleManager.toggleCheckbox(this, spansList, start, strictPrefixCheck = false)
                if (toggled) {
                    anyToggled = true
                    replaceSpans(newSpans)
                }
            }
        }

        if (anyToggled) {
            recordSnapshot(snapshotBefore, force = true)
            mergeBlockSpansFromMarkdown(_spans.toList(), selStart)
        }
        selectionManager.clear()
    }

    /**
     * Removes all inline formatting from the current selection.
     *
     * - **With a selection**: every [MarkupStyleRange] overlapping the selected range is
     *   trimmed or removed. Spans extending beyond the selection boundaries are preserved
     *   outside the cleared region. An undo snapshot is saved before the operation.
     * - **Without a selection (collapsed cursor)**: all active inline styles at the cursor
     *   are suppressed via [pendingOverrides] set to `false`. No spans are mutated and no
     *   snapshot is saved.
     *
     * Block styles (list prefixes, blockquotes) are not affected.
     */
    fun clearAllStyles() {
        val (selStart, selEnd) = resolvedSelection()

        if (selStart == selEnd) {
            pendingOverrides = pendingOverrides.toMutableMap().apply {
                StyleSets.allInline.filter { hasStyle(it) }.forEach { put(it, false) }
                _spans.filter { it.style is MarkupStyle.Link && selStart > it.start && selStart <= it.end }
                    .forEach { put(it.style, false) }
            }
            return
        }

        saveSnapshot(force = true)

        val updatedSpans = _spans.flatMap { span ->
            val preserve = BlockStyleManager.isBlockStyle(span.style) ||
                span.style is MarkupStyle.Mention ||
                span.style is MarkupStyle.Passthrough
            if (preserve) listOf(span) else SpanManager.subtractRange(span, selStart, selEnd)
        }

        replaceSpans(SpanManager.consolidateSpans(updatedSpans))
        clearPendingOverrides()
        selectionManager.clear()
    }

    /**
     * Toggles a link on the current selection.
     * If the cursor is inside an existing link, it opens it for editing.
     * If there is a selection, it wraps it in a link and opens it for editing.
     */
    fun toggleLink() {
        val (selStart, selEnd) = resolvedSelection()
        
        val existingLink = _spans.find { it.style is MarkupStyle.Link && selStart >= it.start && selStart <= it.end }
        if (existingLink != null) {
            editLink(existingLink)
            return
        }
        
        if (selStart != selEnd) {
            saveSnapshot(force = true)
            val newLinkStyle = MarkupStyle.Link("")
            val newSpan = MarkupStyleRange(newLinkStyle, selStart, selEnd)
            
            val updated = _spans.toMutableList()
            updated.add(newSpan)
            
            replaceSpans(SpanManager.consolidateSpans(updated))
            
            dismissSpanInteraction()
            activeLinkForEditing = _spans.find { it.style == newLinkStyle && it.start == selStart } ?: newSpan
        } else {
            saveSnapshot(force = true)
            val placeholder = "link"
            
            textFieldState.edit { insert(selStart, placeholder) }
            
            val shiftedSpans = SpanManager.shiftSpans(_spans, selStart, placeholder.length)
            
            val newLinkStyle = MarkupStyle.Link("")
            val newSpan = MarkupStyleRange(newLinkStyle, selStart, selStart + placeholder.length)
            
            val updated = shiftedSpans.toMutableList()
            updated.add(newSpan)
            
            replaceSpans(SpanManager.consolidateSpans(updated))
            
            dismissSpanInteraction()
            activeLinkForEditing = _spans.find { it.style == newLinkStyle && it.start == selStart } ?: newSpan
        }
    }

    fun textOf(span: MarkupStyleRange): String {
        val safeStart = span.start.coerceIn(0, text.length)
        val safeEnd = span.end.coerceIn(safeStart, text.length)
        return text.substring(safeStart, safeEnd)
    }

    fun markdownOf(span: MarkupStyleRange): String =
        (span.style as? MarkupStyle.Passthrough)?.rawMarkdown ?: toMarkdown(span.start, span.end)

    fun removeSpan(span: MarkupStyleRange) {
        val index = _spans.indexOf(span)
        if (index == -1) return
        saveSnapshot(force = true)
        val remaining = _spans.toMutableList().apply { removeAt(index) }
        replaceSpans(SpanManager.consolidateSpans(remaining))
        if (activeLinkForEditing == span) activeLinkForEditing = null
        if (activeSpanInteraction?.span == span) dismissSpanInteraction()
        selectionManager.clear()
    }

    fun editLink(span: MarkupStyleRange) {
        if (span.style is MarkupStyle.Link && span in _spans) {
            dismissSpanInteraction()
            activeLinkForEditing = span
        }
    }

    fun dismissLinkEdit() {
        activeLinkForEditing = null
    }

    fun openSpanInteraction(
        span: MarkupStyleRange,
        trigger: SpanTrigger = SpanTrigger.Programmatic,
        inputDevice: SpanInputDevice = SpanInputDevice.Programmatic,
        overlappingSpans: List<MarkupStyleRange> = listOf(span),
        hitOffset: Int = span.start,
    ) {
        if (span !in _spans) return
        activeSpanInteraction = SpanInteractionRequest(
            span = span,
            trigger = trigger,
            inputDevice = inputDevice,
            overlappingSpans = overlappingSpans,
            hitOffset = hitOffset,
        )
    }

    fun dismissSpanInteraction() {
        activeSpanInteraction = null
    }

    fun replaceSpanText(
        span: MarkupStyleRange,
        replacement: String,
        keepStyle: Boolean = false,
    ) {
        replaceSpanInternal(span, replacement, if (keepStyle) span.style else null)
    }

    fun replaceMention(
        span: MarkupStyleRange,
        newDisplay: String,
        newScheme: String = (span.style as? MarkupStyle.Mention)?.scheme ?: "mention",
        newId: String = (span.style as? MarkupStyle.Mention)?.id ?: "",
    ) {
        replaceSpanInternal(
            span = span,
            replacement = newDisplay,
            replacementStyle = MarkupStyle.Mention(id = newId, display = newDisplay, scheme = newScheme),
        )
        updateActiveTrigger(null)
    }

    /**
     * Updates an existing link's display text and URL.
     *
     * @param span The current link span to update.
     * @param newText The new display text for the link.
     * @param newUrl The new URL to associate with the link.
     */
    fun updateLink(span: MarkupStyleRange, newText: String, newUrl: String) {
        replaceSpanInternal(span, newText, MarkupStyle.Link(newUrl))
    }

    fun updateCodeFenceLanguage(span: MarkupStyleRange, newLanguage: String) {
        val index = _spans.indexOf(span)
        if (index == -1) return
        val style = span.style as? MarkupStyle.Passthrough ?: return
        val info = CodeFenceUtils.parseOpening(style.rawMarkdown) ?: return
        val updatedRaw = CodeFenceUtils.replaceLanguage(style.rawMarkdown, newLanguage) ?: return
        if (updatedRaw == style.rawMarkdown) return

        val oldOpeningEndAbs = span.start + info.openingLineEnd
        val newOpeningLine = updatedRaw.substring(0, updatedRaw.indexOf('\n').let { if (it == -1) updatedRaw.length else it })
        val lengthDiff = updatedRaw.length - style.rawMarkdown.length

        val prevSel = textFieldState.selection
        val safeOldOpenEnd = oldOpeningEndAbs.coerceIn(span.start, textFieldState.text.length)
        val newOpenEndAbs = span.start + newOpeningLine.length
        fun mapOffset(offset: Int): Int = when {
            offset < span.start -> offset
            offset <= safeOldOpenEnd -> offset.coerceAtMost(newOpenEndAbs)
            else -> offset + lengthDiff
        }

        saveSnapshot(force = true)

        textFieldState.edit {
            replace(span.start, oldOpeningEndAbs.coerceIn(span.start, length), newOpeningLine)
            val newStart = mapOffset(prevSel.start).coerceIn(0, length)
            val newEnd = mapOffset(prevSel.end).coerceIn(0, length)
            this.selection = TextRange(newStart, newEnd)
        }

        val remaining = _spans.toMutableList().apply { removeAt(index) }
        val shifted = SpanManager.shiftSpans(remaining, oldOpeningEndAbs, lengthDiff)
        val updatedSpan = MarkupStyleRange(
            style = MarkupStyle.Passthrough(updatedRaw),
            start = span.start,
            end = span.end + lengthDiff,
        )
        replaceSpans(SpanManager.consolidateSpans(shifted + updatedSpan))
        if (activeSpanInteraction?.span == span) dismissSpanInteraction()
        clearPendingOverrides()
        selectionManager.clear()
    }

    /** Returns `true` when the current selection lies within a fenced code block. */
    fun isInCodeBlock(): Boolean {
        val (selStart, selEnd) = resolvedSelection()
        return findCodeFenceSpan(selStart, selEnd) != null
    }

    /**
     * Inserts a horizontal rule (`---`) at the current selection, ensuring a preceding blank line
     * when needed so CommonMark does not parse it as a Setext heading, and places the cursor on
     * the following line.
     */
    fun insertHorizontalRule() {
        saveSnapshot(force = true)
        clearPendingOverrides()
        updateActiveTrigger(null)

        val (selStart, selEnd) = resolvedSelection()
        val rawText = textFieldState.text
        val prefix = when {
            selStart == 0 -> ""
            rawText[selStart - 1] == '\n' -> {
                val prevLineStart = BlockStyleManager.lineStartAt(rawText, selStart - 1)
                val prevLineBlank = (prevLineStart until (selStart - 1)).all {
                    rawText[it] == ' ' || rawText[it] == '\t'
                }
                if (prevLineBlank) "" else "\n"
            }
            else -> "\n\n"
        }
        val inserted = "$prefix---\n"

        textFieldState.edit {
            replace(selStart, selEnd, inserted)
            selection = TextRange(selStart + inserted.length)
            processInput(this)
        }
        selectionManager.clear()
    }

    /**
     * Wraps the selected line(s) in a fenced code block, or unwraps the enclosing
     * code block when the selection is already inside one.
     */
    fun toggleCodeBlock() {
        val (selStart, selEnd) = resolvedSelection()
        val existingFence = findCodeFenceSpan(selStart, selEnd)
        val snapshotBefore = getCurrentSnapshot()

        clearPendingOverrides()
        updateActiveTrigger(null)

        val baseSpans: List<MarkupStyleRange>
        val newCursor: Int

        if (existingFence != null) {
            val (span, info) = existingFence
            val raw = (span.style as MarkupStyle.Passthrough).rawMarkdown
            val bodyRange = CodeFenceUtils.extractBodyRange(raw, info)
            val body = CodeFenceUtils.extractBody(raw, info)
            val newStart = span.start + (selStart - span.start - bodyRange.first).coerceIn(0, body.length)
            val newEnd = span.start + (selEnd - span.start - bodyRange.first).coerceIn(0, body.length)

            textFieldState.edit {
                val safeEnd = span.end.coerceIn(span.start, length)
                replace(span.start, safeEnd, body)
                this.selection = TextRange(newStart.coerceIn(0, length), newEnd.coerceIn(0, length))
            }
            val remaining = _spans.filterNot { it === span }
            baseSpans = SpanManager.spliceRange(remaining, span.start, span.end, body.length)
            newCursor = newStart
            if (activeSpanInteraction?.span == span) dismissSpanInteraction()
        } else {
            val currentText = text
            val lineStarts = BlockStyleManager.selectedLineStarts(
                currentText,
                selStart,
                selEnd,
                excludeTrailingNewlineBoundary = true,
            )
            val blockStart = lineStarts.first()
            val blockEnd = BlockStyleManager.lineEndAt(currentText, lineStarts.last())
            val blockText = currentText.substring(blockStart, blockEnd)
            val fence = "`".repeat(maxOf(3, longestBacktickRun(blockText) + 1))
            val wrapped = "$fence\n$blockText\n$fence"
            val openLen = fence.length + 1
            val newStart = selStart + openLen
            val newEnd = (selEnd + openLen).coerceAtMost(blockStart + openLen + blockText.length)

            textFieldState.edit {
                replace(blockStart, blockEnd, wrapped)
                this.selection = TextRange(newStart.coerceIn(0, length), maxOf(newStart, newEnd).coerceIn(0, length))
            }
            val stripped = if (blockStart < blockEnd) {
                _spans.flatMap { SpanManager.subtractRange(it, blockStart, blockEnd) }
            } else {
                _spans.toList()
            }
            baseSpans = SpanManager.spliceRange(stripped, blockStart, blockEnd, wrapped.length)
            newCursor = newStart
        }

        recordSnapshot(snapshotBefore, force = true)
        reparseAfterCodeFenceToggle(baseSpans, newCursor)
        selectionManager.clear()
    }

    private fun findCodeFenceSpan(selStart: Int, selEnd: Int): Pair<MarkupStyleRange, CodeFenceInfo>? {
        for (span in _spans) {
            val raw = (span.style as? MarkupStyle.Passthrough)?.rawMarkdown ?: continue
            if (selStart < span.start || selEnd > span.end) continue
            val info = CodeFenceUtils.parseOpening(raw) ?: continue
            return span to info
        }
        return null
    }

    private fun longestBacktickRun(value: String): Int {
        var maxRun = 0
        var run = 0
        for (ch in value) {
            if (ch == '`') {
                run++
                if (run > maxRun) maxRun = run
            } else {
                run = 0
            }
        }
        return maxRun
    }

    private fun reparseAfterCodeFenceToggle(baseSpans: List<MarkupStyleRange>, cursor: Int) {
        val currentText = text
        val result = MarkdownProcessor.process(currentText, cursor, triggerConfigs)
        val nonBlockBase = baseSpans.filterNot { BlockStyleManager.isBlockStyle(it.style) }
        if (result == null) {
            replaceSpans(SpanManager.consolidateSpans(nonBlockBase))
            return
        }
        val mappedBase = if (result.rawDeletions.isNotEmpty()) {
            val mapper = MarkdownProcessor.DeletionMapper(result.rawDeletions)
            val cleanLen = result.cleanText.length
            textFieldState.edit {
                replace(0, length, result.cleanText)
                selection = TextRange(result.newCursorPosition.coerceIn(0, length))
            }
            nonBlockBase.mapNotNull { span ->
                val s = mapper.map(span.start, cleanLen)
                val e = mapper.map(span.end, cleanLen)
                if (s < e) span.copy(start = s, end = e) else null
            }
        } else {
            nonBlockBase
        }
        val suppressors = result.newSpans.filter {
            it.style is MarkupStyle.InlineCode || it.style is MarkupStyle.Passthrough
        }
        val filteredBase = if (suppressors.isNotEmpty()) {
            SmartParseRange.suppressInlineStylesInRanges(mappedBase, suppressors)
        } else {
            mappedBase
        }
        replaceSpans(SpanManager.consolidateSpans(SpanManager.mergeSpans(filteredBase, result.newSpans)))
    }

    private fun replaceSpanInternal(
        span: MarkupStyleRange,
        replacement: String,
        replacementStyle: MarkupStyle?,
    ) {
        val index = _spans.indexOf(span)
        if (index == -1) return

        saveSnapshot(force = true)

        textFieldState.edit {
            replace(span.start, span.end, replacement)
            this.selection = TextRange(span.start + replacement.length)
        }

        val remainingSpans = _spans.toMutableList().apply { removeAt(index) }
        val shiftedSpans = SpanManager.spliceRange(remainingSpans, span.start, span.end, replacement.length)
        val updatedSpans = if (replacementStyle != null && replacement.isNotEmpty()) {
            shiftedSpans + MarkupStyleRange(
                style = replacementStyle,
                start = span.start,
                end = span.start + replacement.length,
            )
        } else {
            shiftedSpans
        }

        replaceSpans(SpanManager.consolidateSpans(updatedSpans))
        if (activeLinkForEditing == span) activeLinkForEditing = null
        if (activeSpanInteraction?.span == span) dismissSpanInteraction()
        clearPendingOverrides()
        selectionManager.clear()
    }
 
    /**
     * Returns `true` if the given [style] is active at the current selection or cursor.
     *
     * - **Block styles**: delegates to [BlockStyleManager.hasBlockStyle], which inspects
     *   the line prefix at the cursor position.
     * - **Inline styles with a pending override**: the override value takes precedence over
     *   any underlying span, allowing the user to toggle a style on or off at a collapsed
     *   cursor before typing.
     * - **Inline styles with a selection**: returns `true` only if a span of the given style
     *   fully covers the entire selected range.
     * - **Inline styles with a collapsed cursor**: returns `true` if the cursor sits inside
     *   (or at the end boundary of) a span of the given style.
     *
     * @param style The [MarkupStyle] to query.
     */
    fun hasStyle(style: MarkupStyle): Boolean {
        if (BlockStyleManager.isBlockStyle(style)) {
            return BlockStyleManager.hasBlockStyle(textFieldState.text, selection, style)
        }
        
        if (style is MarkupStyle.Link && style.url.isEmpty()) {
            val (selStart, selEnd) = resolvedSelection()
            return if (selStart == selEnd) {
                _spans.any { it.style is MarkupStyle.Link && selStart >= it.start && selStart <= it.end }
            } else {
                _spans.any { it.style is MarkupStyle.Link && it.start <= selStart && it.end >= selEnd }
            }
        }

        if (pendingOverrides.containsKey(style)) return pendingOverrides[style] == true

        if (style in StyleSets.allHeadings) {
            val (selStart, selEnd) = resolvedSelection()
            val rawText = textFieldState.text
            val startLine = BlockStyleManager.lineStartAt(rawText, selStart)
            val endLine = BlockStyleManager.lineEndAt(rawText, selEnd)
            return _spans.any { span ->
                span.style == style && span.start <= startLine && span.end >= endLine
            }
        }

        val (selStart, selEnd) = resolvedSelection()
        return if (selStart == selEnd) {
            _spans.any { span -> span.style == style && selStart > span.start && selStart <= span.end }
        } else {
            val adjustedEnd = if (selEnd > selStart) selEnd - 1 else selEnd
            _spans.any { span -> span.style == style && span.start <= selStart && span.end > adjustedEnd }
        }
    }

    /**
     * Returns `true` if the given [style] is applied at a specific character [index].
     *
     * Unlike [hasStyle], this does not consider the current selection or pending overrides —
     * it is a direct point-in-time query against the span list. Used by
     * [BlockStyleManager.handleSmartEnter] to determine whether a line start carries a list
     * or blockquote style.
     *
     * @param index The character index to query (span range is start-inclusive, end-exclusive).
     * @param style The [MarkupStyle] to check for.
     */
    fun isStyleAt(index: Int, style: MarkupStyle): Boolean =
        _spans.any { it.style == style && index >= it.start && index < it.end }

    /**
     * Clears all entries in [pendingOverrides].
     *
     * Called automatically when the cursor moves or a character is inserted without an active
     * override. Can also be called explicitly to reset typing intent, e.g. when the editor
     * loses focus.
     */
    fun clearPendingOverrides() {
        if (pendingOverrides.isNotEmpty()) pendingOverrides = emptyMap()
    }

    // -------------------------------------------------------------------------
    // Undo / redo
    // -------------------------------------------------------------------------

    /**
     * Reverts the editor to the previous state in the undo history.
     *
     * The current state is pushed onto the redo stack so it can be restored with [redo].
     * Both [text] and [spans] are restored; [pendingOverrides] and the remembered selection
     * are cleared. Has no effect if [canUndo] is `false`. If [onUndo] is set, invokes
     * [onUndo] instead of using the internal history stack.
     */
    fun undo() {
        onUndo?.let {
            it()
            return
        }
        val previousState = historyManager.undo(getCurrentSnapshot())
        if (previousState != null) {
            restoreSnapshot(previousState)
            selectionManager.clear()
        }
    }

    /**
     * Reapplies the most recently undone state from the redo stack.
     *
     * The current state is pushed back onto the undo stack. Both [text] and [spans] are
     * restored; [pendingOverrides] and the remembered selection are cleared. Has no effect
     * if [canRedo] is `false`. If [onRedo] is set, invokes [onRedo] instead of using the
     * internal history stack.
     */
    fun redo() {
        onRedo?.let {
            it()
            return
        }
        val nextState = historyManager.redo(getCurrentSnapshot())
        if (nextState != null) {
            restoreSnapshot(nextState)
            selectionManager.clear()
        }
    }

    /**
     * Captures the current exact editor text, selection, and formatting spans.
     */
    fun snapshot(): HyphenSnapshot = HyphenSnapshot(getCurrentSnapshot())

    /**
     * Restores exact editor text, selection, and formatting spans from [snapshot] without
     * re-parsing Markdown or firing [onCheckpoint]. Clears pending overrides, active
     * triggers, span interactions, link editing state, and remembered selection.
     */
    fun restore(snapshot: HyphenSnapshot) {
        restoreSnapshot(snapshot.data)
        selectionManager.clear()
    }

    /**
     * Clears the internal undo/redo stack and resets checkpoint tracking so the next edit
     * emits `force = true`.
     */
    fun clearHistory() {
        historyManager.clear()
        hasEmittedCheckpoint = false
    }

    // -------------------------------------------------------------------------
    // Serialization
    // -------------------------------------------------------------------------

    /**
     * Serializes the current editor content to a Markdown string.
     *
     * Inline styles are wrapped with their corresponding delimiters (e.g. `**bold**`,
     * `*italic*`) and block prefixes (e.g. `- `, `> `) are preserved as-is in the output.
     * The result is suitable for storage, transmission, or pasting into any Markdown-aware
     * surface.
     *
     * An optional character range can be specified to serialize only a substring — used
     * internally by the clipboard integration when the user copies a selection. Out-of-bounds
     * values are clamped silently.
     *
     * @param start Start index of the range to serialize, inclusive. Defaults to `0`.
     * @param end End index of the range to serialize, exclusive. Defaults to [text] length.
     * @return A Markdown-formatted string representing the specified range.
     */
    fun toMarkdown(start: Int = 0, end: Int = textFieldState.text.length): String {
        val docLen = textFieldState.text.length
        val safeStart = start.coerceIn(0, docLen)
        val safeEnd = end.coerceIn(safeStart, docLen)

        if (safeStart == 0 && safeEnd == docLen) {
            _cachedMarkdown?.let { return it }
        }

        val exportSpans = spans.filter { span ->
            val style = span.style
            if (style is MarkupStyle.Mention) style.id.isNotEmpty() else true
        }
        
        val serialized = MarkdownSerializer.serialize(textFieldState.text.toString(), exportSpans, safeStart, safeEnd)
        val result = if (serialized.indexOf('\u00A0') == -1) serialized else serialized.replace('\u00A0', ' ')

        if (safeStart == 0 && safeEnd == docLen) {
            _cachedMarkdown = result
        }
        return result
    }

    /**
     * Programmatically replaces the entire contents of the editor with new Markdown.
     * This resets the undo/redo history and clears any pending overrides.
     * * @param markdown The Markdown string to parse and display.
     */
    fun setMarkdown(markdown: String) {
        val normalized = normalizeLineEndings(markdown)
        val markdownResult = MarkdownProcessor.process(normalized, 0, triggerConfigs)
        applyLoadedMarkdown(normalized, markdownResult)
    }

    /**
     * Same as [setMarkdown] but runs the markdown parsing on [Dispatchers.Default],
     * then applies the result on the calling (main) thread. Call this from a coroutine
     * scope when loading large documents to avoid blocking the UI thread.
     *
     * Example (from a ViewModel):
     * ```kotlin
     * viewModelScope.launch {
     *     state.setMarkdownAsync(loadedMarkdownString)
     * }
     * ```
     *
     * @param markdown The Markdown string to parse and display.
     */
    suspend fun setMarkdownAsync(markdown: String) {
        val normalized = normalizeLineEndings(markdown)
        val markdownResult = withContext(Dispatchers.Default) {
            MarkdownProcessor.process(normalized, 0, triggerConfigs)
        }
        applyLoadedMarkdown(normalized, markdownResult)
    }

    private fun applyLoadedMarkdown(fallbackText: String, markdownResult: MarkdownProcessor.ProcessResult?) {
        textFieldState.edit {
            replace(0, length, markdownResult?.cleanText ?: fallbackText)
        }

        replaceSpans(
            if (markdownResult != null) SpanManager.consolidateSpans(markdownResult.newSpans)
            else emptyList()
        )

        clearPendingOverrides()
        dismissSpanInteraction()
        activeLinkForEditing = null
        selectionManager.clear()
        clearHistory()
    }



    private fun updateActiveTrigger(buffer: TextFieldBuffer, changeOrigin: Int, rawLengthDifference: Int) {
        if (triggerConfigs.isEmpty() && activeTrigger == null) return
        val next = TriggerScanner.resolveActiveTrigger(
            currentText = buffer.asCharSequence(),
            cursor = buffer.selection.start,
            activeTrigger = activeTrigger,
            triggerConfigs = triggerConfigs,
            spans = _spans,
        )
        if (next != activeTrigger) {
            updateActiveTrigger(next)
        }
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private fun applyBlockStyleInternal(style: MarkupStyle) {
        val effectiveSel = selectionManager.effectiveSelection(selection, text.length)
        var shiftedSpans = _spans.toList()
        textFieldState.edit {
            shiftedSpans =
                BlockStyleManager.applyBlockStyle(this, shiftedSpans, effectiveSel, style)
        }
        mergeBlockSpansFromMarkdown(shiftedSpans, selection.start)
    }

    private fun mergeBlockSpansFromMarkdown(baseSpans: List<MarkupStyleRange>, cursor: Int) {
        val result = MarkdownProcessor.process(text, cursor)
        val inlineSpans = baseSpans.filterNot { BlockStyleManager.isBlockStyle(it.style) }
        replaceSpans(
            if (result != null) {
                SpanManager.consolidateSpans(SpanManager.mergeSpans(inlineSpans, result.newSpans))
            } else {
                SpanManager.consolidateSpans(inlineSpans)
            }
        )
    }

    private fun applyInlineStyleInternal(style: MarkupStyle) {
        val isHeading = style in StyleSets.allHeadings

        val (selStart, selEnd) = if (isHeading) {
            val startLine = BlockStyleManager.lineStartAt(text, selection.start)
            val endLine = BlockStyleManager.lineEndAt(text, selection.end)
            startLine to endLine
        } else {
            resolvedSelection()
        }

        if (selStart == selEnd) {
            pendingOverrides = pendingOverrides + (style to !hasStyle(style))

            if (isHeading && pendingOverrides[style] == true) {
                StyleSets.allHeadings.filter { it != style }.forEach { conflicting ->
                    pendingOverrides = pendingOverrides + (conflicting to false)
                }
            }
            return
        }

        var newSpans = SpanManager.toggleStyle(_spans, style, selStart, selEnd)

        val hasHeadingSpan = _spans.any { it.style == style && it.start <= selStart && it.end >= selEnd }
        if (isHeading && !hasHeadingSpan) {
            val otherHeadings = StyleSets.allHeadings.filter { it != style }.toHashSet()

            newSpans = newSpans.flatMap { span ->
                when (span.style) {
                    in otherHeadings -> SpanManager.subtractRange(span, selStart, selEnd)
                    style -> {
                        if (span.start >= selStart && span.end <= selEnd) {
                            val splitSpans = mutableListOf<MarkupStyleRange>()
                            var currentS = span.start
                            while (currentS < span.end) {
                                val nextNewline = text.indexOf('\n', currentS)
                                val eIdx = if (nextNewline == -1 || nextNewline >= span.end) span.end else nextNewline
                                if (currentS < eIdx) {
                                    splitSpans.add(span.copy(start = currentS, end = eIdx))
                                }
                                currentS = eIdx + 1
                            }
                            splitSpans
                        } else {
                            listOf(span)
                        }
                    }
                    else -> {
                        listOf(span)
                    }
                }
            }
        }

        replaceSpans(SpanManager.consolidateSpans(newSpans))

        if (isHeading) {
            pendingOverrides = pendingOverrides.filterKeys { it !in StyleSets.allHeadings }
        }
    }

    private fun getCurrentSnapshot() = EditorSnapshot(text, selection, _spans.toList())

    /**
     * Replaces the full span list atomically and invalidates the serialized Markdown cache.
     * All span mutations must go through this method to keep the cache consistent.
     */
    internal fun replaceSpans(newSpans: List<MarkupStyleRange>) {
        _cachedMarkdown = null
        if (_spans.size == newSpans.size && spansEqual(_spans, newSpans)) {
            return
        }
        _spans.clear()
        _spans.addAll(newSpans)
        spansVersion++
    }

    private fun spansEqual(a: List<MarkupStyleRange>, b: List<MarkupStyleRange>): Boolean {
        for (i in a.indices) {
            if (a[i] != b[i]) return false
        }
        return true
    }

    private fun collectActiveInlineStyles(isNewlineInsertion: Boolean): List<MarkupStyle> {
        val overrides = pendingOverrides
        val (selStart, selEnd) = resolvedSelection()
        val isCollapsed = selStart == selEnd
        val adjustedEnd = if (selEnd > selStart) selEnd - 1 else selEnd

        val activeFromSpans = if (_spans.isEmpty()) {
            emptySet()
        } else {
            var set: HashSet<MarkupStyle>? = null
            for (i in _spans.indices) {
                val span = _spans[i]
                val style = span.style
                if (style !in StyleSets.allInline) continue
                val isHeading = style in StyleSets.allHeadings
                if (isHeading && overrides[style] != true) continue
                if (!isNewlineInsertion && !isHeading && overrides.containsKey(style)) continue
                val covered = when {
                    isNewlineInsertion -> selStart > span.start && selStart < span.end
                    isCollapsed -> selStart > span.start && selStart <= span.end
                    else -> span.start <= selStart && span.end > adjustedEnd
                }
                if (covered) {
                    if (set == null) set = HashSet()
                    set.add(style)
                }
            }
            set ?: emptySet()
        }

        var result: MutableList<MarkupStyle>? = null
        for (style in StyleSets.allInline) {
            val isHeading = style in StyleSets.allHeadings
            if (isHeading && overrides[style] != true) continue
            val isActive = if (isNewlineInsertion) {
                style in activeFromSpans
            } else if (overrides.containsKey(style)) {
                overrides[style] == true
            } else {
                style in activeFromSpans
            }
            if (isActive) {
                if (result == null) result = ArrayList()
                result.add(style)
            }
        }
        return result ?: emptyList()
    }

    private fun charsEqual(a: CharSequence, b: CharSequence): Boolean {
        val len = a.length
        if (len != b.length) return false
        for (i in 0 until len) {
            if (a[i] != b[i]) return false
        }
        return true
    }

    private fun containsChar(text: CharSequence, target: Char, start: Int, end: Int): Boolean {
        for (i in start until end) {
            if (text[i] == target) return true
        }
        return false
    }

    private fun sliceEquals(text: CharSequence, start: Int, end: Int, other: String): Boolean {
        if (end - start != other.length) return false
        for (i in other.indices) {
            if (text[start + i] != other[i]) return false
        }
        return true
    }

    internal fun saveSnapshot(force: Boolean = false) {
        val callback = onCheckpoint
        if (!historyEnabled && callback == null) return

        val shouldSaveInternal = historyEnabled && (force || !historyManager.isDebouncing(false))
        if (historyEnabled && !shouldSaveInternal) {
            historyManager.refreshDebounce()
        }
        if (!shouldSaveInternal && callback == null) return

        val snapshot = getCurrentSnapshot()
        if (shouldSaveInternal) {
            historyManager.saveSnapshot(snapshot, force)
        }
        if (callback != null) {
            hasEmittedCheckpoint = true
            callback(HyphenSnapshot(snapshot), force)
        }
    }

    private fun recordSnapshot(snapshot: EditorSnapshot, force: Boolean) {
        if (historyEnabled) {
            historyManager.saveSnapshot(snapshot, force)
        }
        onCheckpoint?.let { callback ->
            hasEmittedCheckpoint = true
            callback(HyphenSnapshot(snapshot), force)
        }
    }

    private fun normalizeLineEndings(text: String): String =
        if (text.indexOf('\r') == -1) text else text.replace("\r\n", "\n").replace('\r', '\n')

    private fun restoreSnapshot(snapshot: EditorSnapshot) {
        isUndoingOrRedoing = true
        textFieldState.edit {
            replace(0, length, snapshot.text)
            this.selection = snapshot.selection
        }
        replaceSpans(snapshot.spans)
        clearPendingOverrides()
        updateActiveTrigger(null)
        dismissSpanInteraction()
        activeLinkForEditing = null
        isUndoingOrRedoing = false
    }
}

/**
 * Creates and remembers a [HyphenTextState] across recompositions.
 *
 * @param initialText Plain text or Markdown string used to seed the editor on creation.
 *   See [HyphenTextState] for details on how Markdown is parsed at initialization.
 * @param triggerConfigs Optional list of [TriggerConfig] triggers (like `@` or `#`) to configure
 *   autocompletion and parse mentions in [initialText] on creation. Defaults to an empty list.
 */
@Composable
fun rememberHyphenTextState(
    initialText: String = "",
    triggerConfigs: List<TriggerConfig> = emptyList()
): HyphenTextState = remember {
    HyphenTextState(initialText, triggerConfigs)
}

/**
 * Emits the serialized Markdown string whenever the text or formatting changes.
 * * Useful for observing state changes in a reactive pipeline, such as collecting
 * updates in a ViewModel or applying debouncing before saving to a database.
 */
val HyphenTextState.markdownFlow: Flow<String>
    get() = snapshotFlow { this.toMarkdown() }