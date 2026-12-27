package com.denser.hyphen.state

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.insert
import androidx.compose.ui.text.TextRange
import com.denser.hyphen.markdown.CodeFenceUtils
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.StyleSets

internal object BlockStyleManager {

    private fun isSpaceOrNbsp(c: Char): Boolean = c == ' ' || c == '\u00A0'

    internal fun lineStartAt(text: CharSequence, index: Int): Int {
        val prevNl = text.lastIndexOf('\n', (index - 1).coerceAtLeast(0))
        return if (prevNl == -1) 0 else prevNl + 1
    }

    internal fun lineEndAt(text: CharSequence, lineStart: Int): Int {
        val nextNl = text.indexOf('\n', lineStart)
        return if (nextNl == -1) text.length else nextNl
    }

    internal fun leadingIndentLength(text: CharSequence, start: Int = 0, end: Int = text.length): Int {
        var i = start
        while (i < end && (text[i] == ' ' || text[i] == '\t')) i++
        return i - start
    }

    internal fun selectedLineStarts(
        text: CharSequence,
        selStart: Int,
        selEnd: Int,
        excludeTrailingNewlineBoundary: Boolean = true,
    ): List<Int> {
        val lineStarts = mutableListOf(lineStartAt(text, selStart))
        var currentStart = lineStarts[0]
        while (currentStart < selEnd) {
            val nextNewline = text.indexOf('\n', currentStart)
            if (nextNewline == -1 || nextNewline >= selEnd) break
            if (excludeTrailingNewlineBoundary && nextNewline == selEnd - 1 && selStart != selEnd) break
            currentStart = nextNewline + 1
            lineStarts.add(currentStart)
        }
        return lineStarts
    }

    private fun matchCheckboxPrefixLength(unindentedLine: String, checked: Boolean): Int {
        if (unindentedLine.length < 6) return 0
        val marker = unindentedLine[0]
        if (marker != '-' && marker != '*') return 0
        if (!isSpaceOrNbsp(unindentedLine[1])) return 0
        if (unindentedLine[2] != '[' || unindentedLine[4] != ']') return 0
        val checkChar = unindentedLine[3]
        val validCheck = if (checked) checkChar == 'x' || checkChar == 'X' else checkChar == ' ' || checkChar == '\t'
        if (!validCheck || !isSpaceOrNbsp(unindentedLine[5])) return 0
        return 6
    }

    internal fun matchCheckboxUncheckedPrefixLength(unindentedLine: String): Int =
        matchCheckboxPrefixLength(unindentedLine, checked = false)

    internal fun matchCheckboxCheckedPrefixLength(unindentedLine: String): Int =
        matchCheckboxPrefixLength(unindentedLine, checked = true)

    internal fun matchBulletPrefixLength(unindentedLine: String): Int {
        if (unindentedLine.length < 2) return 0
        val marker = unindentedLine[0]
        if (marker != '-' && marker != '*' && marker != '•') return 0
        if (!isSpaceOrNbsp(unindentedLine[1])) return 0
        return 2
    }

    internal fun matchOrderedPrefixLength(unindentedLine: String): Int {
        var i = 0
        while (i < unindentedLine.length && unindentedLine[i] in '0'..'9') i++
        if (i == 0 || i + 1 >= unindentedLine.length) return 0
        if (unindentedLine[i] != '.') return 0
        if (!isSpaceOrNbsp(unindentedLine[i + 1])) return 0
        return i + 2
    }

    internal fun matchBlockquotePrefixLength(line: String): Int {
        if (line.length < 2) return 0
        if (line[0] != '>' || !isSpaceOrNbsp(line[1])) return 0
        return 2
    }

    private fun isCheckboxPrefixOnly(unindentedLine: String): Boolean {
        if (unindentedLine.length !in 5..6) return false
        val marker = unindentedLine[0]
        if (marker != '-' && marker != '*') return false
        if (!isSpaceOrNbsp(unindentedLine[1])) return false
        if (unindentedLine[2] != '[' || unindentedLine[4] != ']') return false
        return unindentedLine.length == 5 || isSpaceOrNbsp(unindentedLine[5])
    }

    private fun isBulletPrefixOnly(unindentedLine: String): Boolean {
        if (unindentedLine.length !in 1..2) return false
        val marker = unindentedLine[0]
        if (marker != '-' && marker != '*' && marker != '•') return false
        return unindentedLine.length == 1 || isSpaceOrNbsp(unindentedLine[1])
    }

    private fun isOrderedPrefixOnly(unindentedLine: String): Boolean {
        var i = 0
        while (i < unindentedLine.length && unindentedLine[i] in '0'..'9') i++
        if (i == 0 || i >= unindentedLine.length || unindentedLine[i] != '.') return false
        return i + 1 == unindentedLine.length ||
            (i + 2 == unindentedLine.length && isSpaceOrNbsp(unindentedLine[i + 1]))
    }

    private fun isBlockquotePrefixOnly(fullLineText: String): Boolean {
        if (fullLineText.length !in 1..2) return false
        if (fullLineText[0] != '>') return false
        return fullLineText.length == 1 || isSpaceOrNbsp(fullLineText[1])
    }

    fun isBlockStyle(style: MarkupStyle): Boolean {
        return style in StyleSets.allBlock
    }

    fun hasBlockStyle(text: CharSequence, selection: TextRange, style: MarkupStyle): Boolean {
        val selStart = minOf(selection.start, selection.end)
        val selEnd = maxOf(selection.start, selection.end)
        val lineStarts = selectedLineStarts(text, selStart, selEnd, excludeTrailingNewlineBoundary = false)

        return lineStarts.any { start ->
            val end = lineEndAt(text, start)
            val lineText = text.substring(start, end)
            val unindented = lineText.substring(leadingIndentLength(lineText))

            when (style) {
                is MarkupStyle.CheckboxUnchecked -> matchCheckboxUncheckedPrefixLength(unindented) > 0
                is MarkupStyle.CheckboxChecked -> matchCheckboxCheckedPrefixLength(unindented) > 0
                is MarkupStyle.BulletList -> matchBulletPrefixLength(unindented) > 0 &&
                    matchCheckboxUncheckedPrefixLength(unindented) == 0 &&
                    matchCheckboxCheckedPrefixLength(unindented) == 0
                is MarkupStyle.OrderedList -> matchOrderedPrefixLength(unindented) > 0
                is MarkupStyle.Blockquote -> matchBlockquotePrefixLength(lineText) > 0
                is MarkupStyle.H1 -> startsWithAt(text, start, "# ")
                is MarkupStyle.H2 -> startsWithAt(text, start, "## ")
                is MarkupStyle.H3 -> startsWithAt(text, start, "### ")
                is MarkupStyle.H4 -> startsWithAt(text, start, "#### ")
                is MarkupStyle.H5 -> startsWithAt(text, start, "##### ")
                is MarkupStyle.H6 -> startsWithAt(text, start, "###### ")
                else -> false
            }
        }
    }

    private fun startsWithAt(text: CharSequence, start: Int, prefix: String): Boolean {
        if (start < 0 || start + prefix.length > text.length) return false
        for (i in prefix.indices) {
            if (text[start + i] != prefix[i]) return false
        }
        return true
    }

    fun handleSmartEnter(state: HyphenTextState, buffer: TextFieldBuffer): Boolean {
        val bufferText = buffer.asCharSequence()
        val cursor = buffer.selection.start
        if (cursor <= 0) return false

        val lineStart = lineStartAt(bufferText, cursor)
        val lineEnd = lineEndAt(bufferText, lineStart)
        val fullLineText = bufferText.substring(lineStart, lineEnd)

        val indentLen = leadingIndentLength(fullLineText)
        val indent = fullLineText.substring(0, indentLen)
        val unindentedLine = fullLineText.substring(indentLen)

        val styleCheckIndex = lineStart + indentLen

        if (cursor >= lineEnd) {
            val fenceInfo = CodeFenceUtils.parseOpening(fullLineText)
            if (fenceInfo != null && fenceInfo.openingLineEnd == fullLineText.length) {
                val overlapsExistingFence = state.spans.any { span ->
                    val passthrough = span.style as? MarkupStyle.Passthrough ?: return@any false
                    val isClosed = CodeFenceUtils.parseOpening(passthrough.rawMarkdown)?.closingLineStart != null
                    (isClosed && styleCheckIndex in span.start until span.end) ||
                        (lineStart > span.start && lineStart <= span.end)
                }
                if (!overlapsExistingFence) {
                    val closingFence = "\n\n${fenceInfo.indent}${fenceInfo.marker}"
                    buffer.insert(cursor, closingFence)
                    buffer.selection = TextRange(cursor + 1)
                    return true
                }
            }
        }

        val prefixEndOffset = when {
            state.isStyleAt(styleCheckIndex, MarkupStyle.CheckboxUnchecked) ->
                matchCheckboxUncheckedPrefixLength(unindentedLine)
            state.isStyleAt(styleCheckIndex, MarkupStyle.CheckboxChecked) ->
                matchCheckboxCheckedPrefixLength(unindentedLine)
            state.isStyleAt(styleCheckIndex, MarkupStyle.BulletList) ->
                matchBulletPrefixLength(unindentedLine)
            state.isStyleAt(styleCheckIndex, MarkupStyle.OrderedList) ->
                matchOrderedPrefixLength(unindentedLine)
            state.isStyleAt(styleCheckIndex, MarkupStyle.Blockquote) ->
                matchBlockquotePrefixLength(fullLineText)
            else -> 0
        }

        if (prefixEndOffset > 0 && cursor < lineStart + indentLen + prefixEndOffset) {
            return false
        }

        return when {
            state.isStyleAt(styleCheckIndex, MarkupStyle.CheckboxUnchecked) ||
                state.isStyleAt(styleCheckIndex, MarkupStyle.CheckboxChecked) -> {
                if (isCheckboxPrefixOnly(unindentedLine)) {
                    buffer.replace(lineStart, lineEnd, "")
                } else {
                    val prefix = if (unindentedLine.startsWith("*")) "* [ ] " else "- [ ] "
                    buffer.insert(cursor, "\n$indent$prefix")
                }
                true
            }

            state.isStyleAt(styleCheckIndex, MarkupStyle.BulletList) -> {
                if (isBulletPrefixOnly(unindentedLine)) {
                    buffer.replace(lineStart, lineEnd, "")
                } else {
                    val prefix = if (unindentedLine.isNotEmpty()) {
                        val firstChar = unindentedLine[0]
                        if (firstChar == '-' || firstChar == '*' || firstChar == '•') {
                            if (unindentedLine.length >= 2 && isSpaceOrNbsp(unindentedLine[1])) {
                                unindentedLine.take(2)
                            } else {
                                "$firstChar "
                            }
                        } else "- "
                    } else "- "
                    buffer.insert(cursor, "\n$indent$prefix")
                }
                true
            }

            state.isStyleAt(styleCheckIndex, MarkupStyle.OrderedList) -> {
                if (isOrderedPrefixOnly(unindentedLine)) {
                    buffer.replace(lineStart, lineEnd, "")
                } else {
                    val dotIndex = unindentedLine.indexOf('.')
                    val currentNumber = if (dotIndex != -1) unindentedLine.substring(0, dotIndex).toIntOrNull() ?: 1 else 1
                    buffer.insert(cursor, "\n$indent${currentNumber + 1}. ")
                }
                true
            }

            state.isStyleAt(styleCheckIndex, MarkupStyle.Blockquote) -> {
                if (isBlockquotePrefixOnly(fullLineText)) {
                    buffer.replace(lineStart, lineEnd, "")
                } else {
                    buffer.insert(cursor, "\n> ")
                }
                true
            }

            else -> false
        }
    }

    @Suppress("REDUNDANT_ELSE_IN_WHEN")
    fun applyBlockStyle(
        buffer: TextFieldBuffer,
        spans: List<MarkupStyleRange>,
        selection: TextRange,
        style: MarkupStyle
    ): List<MarkupStyleRange> {
        val prefix = when (style) {
            is MarkupStyle.BulletList -> "- "
            is MarkupStyle.OrderedList -> "1. "
            is MarkupStyle.Blockquote -> "> "
            is MarkupStyle.CheckboxUnchecked -> "- [ ] "
            is MarkupStyle.CheckboxChecked -> "- [x] "
            else -> return spans
        }

        val selStart = minOf(selection.start, selection.end)
        val selEnd = maxOf(selection.start, selection.end)
        val bufferText = buffer.asCharSequence().toString()
        val lineStarts = selectedLineStarts(bufferText, selStart, selEnd, excludeTrailingNewlineBoundary = true)

        val firstLineEnd = lineEndAt(bufferText, lineStarts.first())
        val firstLineText = bufferText.substring(lineStarts.first(), firstLineEnd)
        val firstUnindented = firstLineText.substring(leadingIndentLength(firstLineText))

        val isRemoving = when (style) {
            is MarkupStyle.CheckboxUnchecked, is MarkupStyle.CheckboxChecked ->
                matchCheckboxUncheckedPrefixLength(firstUnindented) > 0 ||
                    matchCheckboxCheckedPrefixLength(firstUnindented) > 0
            is MarkupStyle.OrderedList -> matchOrderedPrefixLength(firstUnindented) > 0
            is MarkupStyle.BulletList -> matchBulletPrefixLength(firstUnindented) > 0 &&
                matchCheckboxUncheckedPrefixLength(firstUnindented) == 0 &&
                matchCheckboxCheckedPrefixLength(firstUnindented) == 0
            is MarkupStyle.Blockquote -> matchBlockquotePrefixLength(firstLineText) > 0
            else -> false
        }

        var currentSpans = spans.toList()

        for (i in lineStarts.indices.reversed()) {
            val lineStart = lineStarts[i]
            val lineEnd = bufferText.indexOf('\n', lineStart).let { if (it == -1) buffer.length else it }
            val lineText = bufferText.substring(lineStart, lineEnd)

            val leadingIndentLen = leadingIndentLength(lineText)
            val unindentedText = lineText.substring(leadingIndentLen)

            val orderedLen = matchOrderedPrefixLength(unindentedText)
            val checkboxLen = maxOf(
                matchCheckboxUncheckedPrefixLength(unindentedText),
                matchCheckboxCheckedPrefixLength(unindentedText)
            )
            val bulletLen = matchBulletPrefixLength(unindentedText)
            val blockquoteLen = matchBlockquotePrefixLength(lineText)

            val existingPrefixLen = when {
                orderedLen > 0 -> orderedLen
                checkboxLen > 0 -> checkboxLen
                bulletLen > 0 -> bulletLen
                blockquoteLen > 0 -> blockquoteLen
                else -> 0
            }

            val prefixStart = lineStart + leadingIndentLen

            if (isRemoving) {
                val matchTarget = when (style) {
                    is MarkupStyle.CheckboxUnchecked, is MarkupStyle.CheckboxChecked -> checkboxLen > 0
                    is MarkupStyle.OrderedList -> orderedLen > 0
                    is MarkupStyle.BulletList -> bulletLen > 0 && checkboxLen == 0
                    is MarkupStyle.Blockquote -> blockquoteLen > 0
                    else -> false
                }

                if (matchTarget && existingPrefixLen > 0) {
                    buffer.replace(prefixStart, prefixStart + existingPrefixLen, "")
                    currentSpans = SpanManager.shiftSpans(currentSpans, prefixStart, -existingPrefixLen)
                }
            } else {
                val actualPrefix = if (style is MarkupStyle.OrderedList) "1. " else prefix

                if (existingPrefixLen > 0) {
                    val existingPrefix = unindentedText.take(existingPrefixLen)
                    if (existingPrefix != actualPrefix) {
                        buffer.replace(prefixStart, prefixStart + existingPrefixLen, actualPrefix)
                        val diff = actualPrefix.length - existingPrefixLen
                        currentSpans = SpanManager.shiftSpans(currentSpans, prefixStart, diff, push = true)
                    }
                } else {
                    buffer.insert(prefixStart, actualPrefix)
                    currentSpans = SpanManager.shiftSpans(currentSpans, prefixStart, actualPrefix.length, push = true)
                }
            }
        }

        val listCounters = mutableMapOf<String, Int>()
        var currentLineStart = 0
        while (currentLineStart < buffer.length) {
            val bufferStr = buffer.asCharSequence()
            val nextNewline = bufferStr.indexOf('\n', currentLineStart)
            val lineEnd = if (nextNewline == -1) buffer.length else nextNewline
            val lineText = bufferStr.substring(currentLineStart, lineEnd)
            val indentLen = leadingIndentLength(lineText)
            val indent = lineText.substring(0, indentLen)
            val unindented = lineText.substring(indentLen)
            val oldPrefixLen = matchOrderedPrefixLength(unindented)

            if (oldPrefixLen > 0) {
                val oldPrefix = unindented.take(oldPrefixLen)

                listCounters.keys.removeAll { it.length > indent.length }
                val listCounter = (listCounters[indent] ?: 0) + 1
                listCounters[indent] = listCounter

                val newPrefix = "$listCounter. "
                val prefixStart = currentLineStart + indentLen
                if (oldPrefix != newPrefix) {
                    buffer.replace(prefixStart, prefixStart + oldPrefixLen, newPrefix)
                    val diff = newPrefix.length - oldPrefixLen
                    currentSpans = SpanManager.shiftSpans(currentSpans, prefixStart + oldPrefixLen, diff)
                    currentLineStart = lineEnd + diff + 1
                } else {
                    currentLineStart = lineEnd + 1
                }
            } else {
                val isNestedSubList = lineText.isNotEmpty() && indentLen > 0 && (
                    matchBulletPrefixLength(unindented) > 0 ||
                        matchCheckboxUncheckedPrefixLength(unindented) > 0 ||
                        matchCheckboxCheckedPrefixLength(unindented) > 0
                    )
                if (isNestedSubList) {
                    listCounters.keys.removeAll { it.length >= indent.length }
                } else {
                    listCounters.clear()
                }
                currentLineStart = lineEnd + 1
            }
        }
        return currentSpans
    }

    fun toggleCheckbox(
        buffer: TextFieldBuffer,
        spans: List<MarkupStyleRange>,
        offset: Int,
        strictPrefixCheck: Boolean
    ): Pair<Boolean, List<MarkupStyleRange>> {
        val bufferText = buffer.asCharSequence()
        if (offset < 0 || offset > bufferText.length) return false to spans

        val lineStart = lineStartAt(bufferText, offset)
        val lineEnd = lineEndAt(bufferText, lineStart)
        val lineText = bufferText.substring(lineStart, lineEnd)

        val indentLen = leadingIndentLength(lineText)
        val unindented = lineText.substring(indentLen)
        val prefixStart = lineStart + indentLen
        val isInPrefix = offset >= lineStart && offset <= prefixStart + 6

        if (!strictPrefixCheck || isInPrefix) {
            if (matchCheckboxUncheckedPrefixLength(unindented) > 0) {
                buffer.replace(prefixStart, prefixStart + 6, "- [x] ")
                return true to spans
            }
            if (matchCheckboxCheckedPrefixLength(unindented) > 0) {
                buffer.replace(prefixStart, prefixStart + 6, "- [ ] ")
                return true to spans
            }
        }
        return false to spans
    }

    fun handleIndent(state: HyphenTextState, buffer: TextFieldBuffer, isShift: Boolean, indentSpaces: Int = 2): Boolean {
        val bufferText = buffer.asCharSequence()
        val selStart = minOf(buffer.selection.start, buffer.selection.end)
        val selEnd = maxOf(buffer.selection.start, buffer.selection.end)

        val lineStarts = selectedLineStarts(bufferText, selStart, selEnd, excludeTrailingNewlineBoundary = true)

        val indentString = " ".repeat(indentSpaces.coerceAtLeast(1))

        var modified = false
        var currentSpans = state.spans
        for (start in lineStarts.reversed()) {
            val lineEnd = bufferText.indexOf('\n', start).let { if (it == -1) buffer.length else it }
            val lineText = bufferText.substring(start, lineEnd)
            val indentLen = leadingIndentLength(lineText)

            if (!isShift) {
                buffer.insert(start, indentString)
                currentSpans = SpanManager.shiftSpans(currentSpans, start, indentString.length, push = true)
                modified = true
            } else {
                if (indentLen > 0) {
                    val removeCount = minOf(indentSpaces.coerceAtLeast(1), indentLen)
                    buffer.replace(start, start + removeCount, "")
                    currentSpans = SpanManager.shiftSpans(currentSpans, start, -removeCount)
                    modified = true
                }
            }
        }
        if (modified) {
            state.replaceSpans(currentSpans)
        }
        return modified
    }
}
