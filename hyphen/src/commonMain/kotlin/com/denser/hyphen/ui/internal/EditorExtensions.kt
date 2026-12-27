package com.denser.hyphen.ui.internal

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.platform.Clipboard
import com.denser.hyphen.markdown.CodeFenceUtils
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.state.BlockStyleManager
import com.denser.hyphen.state.HyphenTextState
import com.denser.hyphen.ui.interaction.PassthroughKind
import com.denser.hyphen.ui.interaction.classifyPassthrough
import com.denser.hyphen.ui.style.HyphenStyleConfig

internal fun handleHardwareKeyEvent(
    event: KeyEvent,
    state: HyphenTextState,
    styleConfig: HyphenStyleConfig = HyphenStyleConfig(),
    canEdit: Boolean = true,
    isSingleLine: Boolean = false,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return handleEditorKey(
        key = event.key,
        isPrimaryModifier = event.isCtrlPressed || event.isMetaPressed,
        isShift = event.isShiftPressed,
        isAlt = event.isAltPressed,
        state = state,
        styleConfig = styleConfig,
        canEdit = canEdit,
        isSingleLine = isSingleLine,
    )
}

internal fun handleEditorKey(
    key: Key,
    isPrimaryModifier: Boolean,
    isShift: Boolean,
    isAlt: Boolean,
    state: HyphenTextState,
    styleConfig: HyphenStyleConfig = HyphenStyleConfig(),
    canEdit: Boolean = true,
    isSingleLine: Boolean = false,
): Boolean {
    if (!isPrimaryModifier && !isShift && !isAlt && key == Key.Escape) {
        return when {
            state.activeTrigger != null -> {
                state.dismissActiveTrigger()
                true
            }
            state.activeSpanInteraction != null -> {
                state.dismissSpanInteraction()
                true
            }
            state.activeLinkForEditing != null -> {
                state.dismissLinkEdit()
                true
            }
            else -> false
        }
    }

    if (!canEdit) return false

    fun insertPlainNewline() {
        state.saveSnapshot(force = true)
        state.textFieldState.edit {
            val selStart = minOf(selection.start, selection.end)
            val selEnd = maxOf(selection.start, selection.end)
            replace(selStart, selEnd, "\n")
            state.processInput(this)
        }
    }

    return when {
        isPrimaryModifier && !isShift && !isAlt && key == Key.Enter -> {
            state.toggleCheckbox(state.selection.start)
            true
        }
        state.activeTrigger != null && !isPrimaryModifier && !isShift && !isAlt -> {
            when (key) {
                Key.DirectionDown -> {
                    if (state.suggestionCount > 0) {
                        state.suggestionSelectedIndex = (state.suggestionSelectedIndex + 1) % state.suggestionCount
                        true
                    } else false
                }
                Key.DirectionUp -> {
                    if (state.suggestionCount > 0) {
                        state.suggestionSelectedIndex = (state.suggestionSelectedIndex - 1 + state.suggestionCount) % state.suggestionCount
                        true
                    } else false
                }
                Key.Enter -> {
                    if (state.suggestionCount > 0) {
                        state.suggestionSelectionRequested = true
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
        key == Key.Enter && !isPrimaryModifier && !isAlt -> {
            if (isSingleLine) return false
            var consumed = false
            val hasSelection = !state.selection.collapsed
            if (!hasSelection && !isShift) {
                state.saveSnapshot(force = true)
                state.textFieldState.edit {
                    consumed = BlockStyleManager.handleSmartEnter(state, this)
                    if (consumed) {
                        state.processInput(this)
                    }
                }
            }
            if (!consumed) {
                insertPlainNewline()
                consumed = true
            }
            consumed
        }

        key == Key.Tab && !isPrimaryModifier && !isAlt -> {
            state.saveSnapshot(force = true)
            state.textFieldState.edit {
                BlockStyleManager.handleIndent(state, this, isShift, styleConfig.indentSpaces)
            }
            true
        }

        isPrimaryModifier && !isShift && !isAlt -> {
            when (key) {
                Key.B -> { state.toggleStyle(MarkupStyle.Bold); true }
                Key.I -> { state.toggleStyle(MarkupStyle.Italic); true }
                Key.U -> { state.toggleStyle(MarkupStyle.Underline); true }
                Key.Z -> { state.undo(); true }
                Key.Y -> { state.redo(); true }
                Key.Spacebar -> { state.clearAllStyles(); true }
                Key.One -> { state.toggleStyle(MarkupStyle.H1); true }
                Key.Two -> { state.toggleStyle(MarkupStyle.H2); true }
                Key.Three -> { state.toggleStyle(MarkupStyle.H3); true }
                Key.Four -> { state.toggleStyle(MarkupStyle.H4); true }
                Key.Five -> { state.toggleStyle(MarkupStyle.H5); true }
                Key.Six -> { state.toggleStyle(MarkupStyle.H6); true }
                Key.K -> { state.toggleLink(); true }
                else -> false
            }
        }

        isPrimaryModifier && isShift && !isAlt -> {
            when (key) {
                Key.Enter -> {
                    if (isSingleLine) false else { insertPlainNewline(); true }
                }
                Key.S -> { state.toggleStyle(MarkupStyle.Strikethrough); true }
                Key.H -> { state.toggleStyle(MarkupStyle.Highlight); true }
                Key.X -> { state.toggleStyle(MarkupStyle.Strikethrough); true }
                Key.Z -> { state.redo(); true }
                else -> false
            }
        }

        isPrimaryModifier && isAlt && !isShift && key == Key.X -> {
            state.toggleStyle(MarkupStyle.Strikethrough)
            true
        }

        else -> false
    }
}

@OptIn(ExperimentalFoundationApi::class)
internal fun processMarkdownInput(
    state: HyphenTextState,
    buffer: TextFieldBuffer
) {
    val previousText = state.textFieldState.text
    val newText = buffer.asCharSequence()

    val cursorBefore = state.selection.start
    
    // Check if a single character was deleted (Backspace)
    if (state.selection.collapsed && newText.length == previousText.length - 1 && cursorBefore > 0) {
        if (previousText[cursorBefore - 1] == '\n') {
            val blockedCodeFenceNewline = state.spans.any { span ->
                val passthrough = span.style as? MarkupStyle.Passthrough ?: return@any false
                if (classifyPassthrough(passthrough.rawMarkdown) != PassthroughKind.CodeFence) return@any false
                val info = CodeFenceUtils.parseOpening(passthrough.rawMarkdown) ?: return@any false
                info.closingLineStart != null &&
                    cursorBefore == span.start + info.openingLineEnd + 1 &&
                    CodeFenceUtils.extractBody(passthrough.rawMarkdown, info).isNotEmpty()
            }
            if (blockedCodeFenceNewline) {
                buffer.revertAllChanges()
                return
            }
        }

        val lineStart = BlockStyleManager.lineStartAt(previousText, cursorBefore)

        if (lineStart > 0 && previousText[lineStart - 1] == '\n') {
            val isBlockquote = state.isStyleAt(lineStart, MarkupStyle.Blockquote)
            if (isBlockquote) {
                val lineEnd = BlockStyleManager.lineEndAt(previousText, lineStart)
                val lineText = previousText.substring(lineStart, lineEnd)
                val isPrefixOnly = lineText == "> " || lineText == ">\u00A0"
                if (isPrefixOnly && cursorBefore >= lineStart && cursorBefore <= lineStart + lineText.length) {
                    buffer.insert(lineStart - 1, "\n")
                    buffer.replace(lineStart, lineStart + lineText.length, "")
                    buffer.selection = androidx.compose.ui.text.TextRange(lineStart.coerceAtMost(buffer.length))
                    state.processInput(buffer)
                    return
                }
            }
        }

        val contentStart = lineStart + BlockStyleManager.leadingIndentLength(previousText, lineStart)

        if (state.isStyleAt(contentStart, MarkupStyle.Blockquote) && cursorBefore == contentStart + 2) {
            if (contentStart < buffer.length && buffer.asCharSequence()[contentStart] == '>') {
                val hasSpace = contentStart + 1 < buffer.length &&
                    (buffer.asCharSequence()[contentStart + 1] == ' ' || buffer.asCharSequence()[contentStart + 1] == '\u00A0')
                if (!hasSpace) {
                    buffer.replace(contentStart, contentStart + 1, "")
                }
            }
        } else if ((state.isStyleAt(contentStart, MarkupStyle.CheckboxUnchecked) ||
                state.isStyleAt(contentStart, MarkupStyle.CheckboxChecked)) &&
            cursorBefore == contentStart + 6
        ) {
            val prefixEnd = contentStart + 5
            if (prefixEnd <= buffer.length) {
                val prefix = buffer.asCharSequence().substring(contentStart, prefixEnd)
                if (prefix == "- [ ]" || prefix == "* [ ]" || prefix == "- [x]" || prefix == "* [x]" || prefix == "- [X]" || prefix == "* [X]") {
                    buffer.replace(contentStart, prefixEnd, "")
                }
            }
        }
    }

    val isSoftEnter = run {
        if (!state.selection.collapsed) return@run false
        var newlineInserted = false
        var newlineIndex = -1
        for (i in 0 until buffer.changes.changeCount) {
            val range = buffer.changes.getRange(i)
            val originalRange = buffer.changes.getOriginalRange(i)
            if (originalRange.collapsed) {
                val insertedText = buffer.asCharSequence().substring(range.min, range.max)
                if (insertedText == "\n") {
                    newlineInserted = true
                    newlineIndex = range.min
                    break
                }
            }
        }
        newlineInserted && newlineIndex == cursorBefore
    }

    if (isSoftEnter) {
        buffer.revertAllChanges()
        val handled = BlockStyleManager.handleSmartEnter(state, buffer)
        if (!handled) {
            buffer.insert(cursorBefore, "\n")
        }
    }

    state.processInput(buffer)
}

@Composable
internal expect fun rememberMarkdownClipboard(
    state: HyphenTextState,
    clipboardLabel: String,
    bulletMarker: Char? = null,
): Clipboard