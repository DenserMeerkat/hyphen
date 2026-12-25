package com.denser.hyphen.ui.internal

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.text.TextLayoutResult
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.em
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.state.BlockStyleManager
import com.denser.hyphen.state.HyphenTextState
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
                state.saveSnapshot(force = true)
                state.textFieldState.edit {
                    val selStart = minOf(selection.start, selection.end)
                    val selEnd = maxOf(selection.start, selection.end)
                    replace(selStart, selEnd, "\n")
                    state.processInput(this)
                }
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

        isPrimaryModifier && isShift -> {
            when (key) {
                Key.S -> { state.toggleStyle(MarkupStyle.Strikethrough); true }
                Key.H -> { state.toggleStyle(MarkupStyle.Highlight); true }
                Key.X -> { state.toggleStyle(MarkupStyle.Strikethrough); true }
                Key.Z -> { state.redo(); true }
                else -> false
            }
        }

        isPrimaryModifier && isAlt && key == Key.X -> {
            state.toggleStyle(MarkupStyle.Strikethrough)
            true
        }

        else -> false
    }
}

internal fun applyMarkdownStyles(
    state: HyphenTextState,
    styleConfig: HyphenStyleConfig,
    baseTextStyle: TextStyle,
    buffer: TextFieldBuffer
) {
    with(buffer) {
        val sourceText = state.textFieldState.text.toString()
        val visualEdits = VisualTransform.buildEdits(sourceText, state.spans)
        val visualOffsetCache = HashMap<Int, Int>(state.spans.size * 2 + 4)
        fun cachedToVisual(offset: Int): Int =
            visualOffsetCache.getOrPut(offset) { VisualTransform.toVisual(offset, visualEdits) }

        val hasHeadingAnchor = visualEdits.any { it.isHeadingAnchor }
        if (hasHeadingAnchor) {
            insert(0, "\u200B")
        }
        val adjustment = if (hasHeadingAnchor) 1 else 0

        visualEdits
            .filterNot { it.isHeadingAnchor }
            .asReversed()
            .forEach { edit ->
                val safeStart = (edit.start + adjustment).coerceIn(0, length)
                val safeEnd = (edit.end + adjustment).coerceIn(safeStart, length)
                if (safeStart < length && safeEnd <= length && (safeStart < safeEnd || edit.start == edit.end)) {
                    replace(safeStart, safeEnd, edit.replacement)
                }
            }




        val currentTextSeq = asCharSequence()

        state.spans.forEach { span ->
            val visualStart = cachedToVisual(span.start).coerceIn(0, length)
            val visualEnd = cachedToVisual(span.end).coerceIn(0, length)
            if (visualStart >= visualEnd) return@forEach

            when (span.style) {
                is MarkupStyle.Bold -> addStyle(styleConfig.boldStyle, visualStart, visualEnd)
                is MarkupStyle.Italic -> addStyle(styleConfig.italicStyle, visualStart, visualEnd)
                is MarkupStyle.Underline -> addStyle(styleConfig.underlineStyle, visualStart, visualEnd)
                is MarkupStyle.Strikethrough -> addStyle(styleConfig.strikethroughStyle, visualStart, visualEnd)
                is MarkupStyle.Highlight -> addStyle(styleConfig.highlightStyle, visualStart, visualEnd)
                is MarkupStyle.InlineCode -> addStyle(styleConfig.inlineCodeStyle, visualStart, visualEnd)
                is MarkupStyle.Link -> addStyle(styleConfig.linkStyle, visualStart, visualEnd)
                is MarkupStyle.Mention -> {
                    val customStyle = styleConfig.mentionStyles[span.style.scheme]
                    addStyle(customStyle ?: styleConfig.mentionStyle, visualStart, visualEnd)
                }
                is MarkupStyle.Blockquote -> addStyle(styleConfig.blockquoteTextStyle, visualStart, visualEnd)

                is MarkupStyle.BulletList -> {
                    val lineText = currentTextSeq.substring(visualStart, visualEnd)
                    val leadingSpaces = BlockStyleManager.leadingIndentLength(lineText)
                    val prefixEnd = (visualStart + leadingSpaces + 2).coerceAtMost(visualEnd)
                    styleConfig.bulletListStyle.prefixStyle?.let { addStyle(it, visualStart, prefixEnd) }
                    styleConfig.bulletListStyle.contentStyle?.let { addStyle(it, prefixEnd, visualEnd) }
                }

                is MarkupStyle.OrderedList -> {
                    val lineText = currentTextSeq.substring(visualStart, visualEnd)
                    val leadingSpaces = BlockStyleManager.leadingIndentLength(lineText)
                    val dotIndex = lineText.indexOf('.', leadingSpaces)
                    val prefixLen = if (dotIndex != -1) (dotIndex + 2).coerceAtMost(lineText.length) else leadingSpaces + 3
                    val prefixEnd = (visualStart + prefixLen).coerceAtMost(visualEnd)
                    styleConfig.orderedListStyle.prefixStyle?.let { addStyle(it, visualStart, prefixEnd) }
                    styleConfig.orderedListStyle.contentStyle?.let { addStyle(it, prefixEnd, visualEnd) }
                }

                is MarkupStyle.CheckboxUnchecked -> {
                    val slotStart = visualStart
                    val slotEnd = (visualStart + 2).coerceAtMost(visualEnd)
                    addStyle(SpanStyle(letterSpacing = 0.8.em), slotStart, slotEnd)
                    styleConfig.checkboxUncheckedStyle?.let { addStyle(it, slotEnd, visualEnd) }
                }

                is MarkupStyle.CheckboxChecked -> {
                    val slotStart = visualStart
                    val slotEnd = (visualStart + 2).coerceAtMost(visualEnd)
                    addStyle(SpanStyle(letterSpacing = 0.8.em), slotStart, slotEnd)
                    styleConfig.checkboxCheckedStyle?.let { addStyle(it, slotEnd, visualEnd) }
                }

                is MarkupStyle.H1 -> addStyle(styleConfig.h1Style, visualStart, visualEnd)
                is MarkupStyle.H2 -> addStyle(styleConfig.h2Style, visualStart, visualEnd)
                is MarkupStyle.H3 -> addStyle(styleConfig.h3Style, visualStart, visualEnd)
                is MarkupStyle.H4 -> addStyle(styleConfig.h4Style, visualStart, visualEnd)
                is MarkupStyle.H5 -> addStyle(styleConfig.h5Style, visualStart, visualEnd)
                is MarkupStyle.H6 -> addStyle(styleConfig.h6Style, visualStart, visualEnd)
                is MarkupStyle.Passthrough -> addStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace),
                    visualStart,
                    visualEnd
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
internal fun processMarkdownInput(
    state: HyphenTextState,
    buffer: TextFieldBuffer
) {
    val previousText = state.text
    val newText = buffer.asCharSequence().toString()

    val cursorBefore = state.selection.start
    
    // Check if a single character was deleted (Backspace)
    if (newText.length == previousText.length - 1 && cursorBefore > 0) {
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
                val nlIdx = insertedText.indexOf('\n')
                if (nlIdx != -1) {
                    newlineInserted = true
                    newlineIndex = range.min + nlIdx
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
): Clipboard

internal fun Modifier.drawBlockquotes(
    state: HyphenTextState,
    styleConfig: HyphenStyleConfig,
    textLayoutResult: () -> TextLayoutResult?,
    scrollState: ScrollState,
    horizontalPadding: Dp = 8.dp,
    isSingleLine: Boolean = false,
): Modifier = this.drawBehind {
    val layout = textLayoutResult() ?: return@drawBehind
    val textLen = layout.layoutInput.text.length
    val scrollY = if (isSingleLine) 0 else scrollState.value

    val bqVisualCache = HashMap<Int, Int>()
    fun cachedBqToVisual(offset: Int): Int =
        bqVisualCache.getOrPut(offset) { HyphenOffsetMapper.toVisual(offset, state) }

    val intervals = state.spans
        .filter { it.style is MarkupStyle.Blockquote }
        .mapNotNull { span ->
            val visualStart = cachedBqToVisual(span.start).coerceIn(0, textLen)
            val visualEnd = cachedBqToVisual(span.end).coerceIn(0, textLen)
            if (visualStart > visualEnd) return@mapNotNull null

            val startLine = layout.getLineForOffset(visualStart)
            val endLine = layout.getLineForOffset((visualEnd - 1).coerceAtLeast(visualStart))

            val top = layout.getLineTop(startLine) - scrollY
            val bottom = layout.getLineBottom(endLine) - scrollY
            top to bottom
        }
        .sortedBy { it.first }

    if (intervals.isNotEmpty()) {
        val mergedIntervals = mutableListOf<Pair<Float, Float>>()
        var current = intervals[0]
        for (i in 1 until intervals.size) {
            val next = intervals[i]
            if (next.first <= current.second + 2f) {
                current = current.first to maxOf(current.second, next.second)
            } else {
                mergedIntervals.add(current)
                current = next
            }
        }
        mergedIntervals.add(current)

        val bqStyle = styleConfig.blockquoteStyle
        val isRtl = layout.layoutInput.layoutDirection == LayoutDirection.Rtl

        mergedIntervals.forEach { (top, bottom) ->
            // Draw background with slightly rounded corners
            val bgLeft = if (isRtl) horizontalPadding.toPx() else 0f
            drawRoundRect(
                color = bqStyle.backgroundColor,
                topLeft = Offset(bgLeft, top),
                size = Size(size.width - horizontalPadding.toPx(), bottom - top),
                cornerRadius = CornerRadius(bqStyle.cornerRadius.toPx())
            )

            // Draw thick border on the right for RTL, left for LTR
            val borderWidth = bqStyle.borderWidth.toPx()
            val borderX = if (isRtl) size.width - borderWidth else 0f
            drawRoundRect(
                color = bqStyle.borderColor,
                topLeft = Offset(borderX, top),
                size = Size(borderWidth, bottom - top),
                cornerRadius = CornerRadius(bqStyle.borderCornerRadius.toPx())
            )
        }
    }
}