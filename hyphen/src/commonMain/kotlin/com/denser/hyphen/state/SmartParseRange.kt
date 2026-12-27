package com.denser.hyphen.state

import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.StyleSets

internal object SmartParseRange {

    fun compute(
        previousText: CharSequence,
        newText: CharSequence,
        changeOrigin: Int,
        cursorPosition: Int,
        rawLengthDifference: Int,
        isPasting: Boolean,
        isNewlineInsertion: Boolean,
        deletedNewlines: Boolean,
        safeSpans: List<MarkupStyleRange>,
    ): IntRange? {
        if (isPasting) return null

        val editEnd = if (rawLengthDifference > 0) cursorPosition else changeOrigin
        val lineStart = BlockStyleManager.lineStartAt(newText, changeOrigin)
        val safeLineEnd = maxOf(lineStart, BlockStyleManager.lineEndAt(newText, editEnd.coerceAtMost(newText.length)))

        val editedLine = newText.substring(lineStart, safeLineEnd)
        val prevLineStart = BlockStyleManager.lineStartAt(previousText, changeOrigin)
        val prevLineEnd = BlockStyleManager.lineEndAt(previousText, changeOrigin.coerceAtMost(previousText.length))
        val prevLine = if (prevLineStart <= prevLineEnd) previousText.substring(prevLineStart, prevLineEnd) else ""

        val trimmedNew = editedLine.trimStart()
        val trimmedPrev = prevLine.trimStart()
        val touchesFenceOrTable = trimmedNew.startsWith("```") ||
            trimmedNew.startsWith("~~~") ||
            trimmedPrev.startsWith("```") ||
            trimmedPrev.startsWith("~~~") ||
            trimmedNew.startsWith("|") ||
            trimmedPrev.startsWith("|")

        val touchesHtmlBlock = startsLikeHtmlTagOrAutolink(trimmedNew) ||
            startsLikeHtmlTagOrAutolink(trimmedPrev)

        val newIsQuote = trimmedNew.startsWith(">")
        val prevIsQuote = trimmedPrev.startsWith(">")
        val quoteChanged = newIsQuote != prevIsQuote
        val quoteMayNestStructure = newIsQuote && !isNewlineInsertion && !deletedNewlines &&
            trimmedNew.removePrefix(">").trimStart().let {
                it.startsWith(">") || it.startsWith("```") || it.startsWith("~~~") ||
                    it.startsWith("|") || startsLikeHtmlTagOrAutolink(it)
            }

        if (touchesFenceOrTable || touchesHtmlBlock || quoteChanged || quoteMayNestStructure) return null

        val overlapsPassthrough = safeSpans.any { span ->
            span.style is MarkupStyle.Passthrough &&
                span.start <= editEnd &&
                span.end >= changeOrigin
        }
        if (overlapsPassthrough) return null

        if (isNewlineInsertion || deletedNewlines) {
            if (newIsQuote || prevIsQuote) return null
            var blockStart = lineStart
            while (blockStart > 0) {
                val prevNl = newText.lastIndexOf('\n', (blockStart - 2).coerceAtLeast(0))
                val prevStart = if (prevNl == -1) 0 else prevNl + 1
                val prevLineEmpty = (prevStart until (blockStart - 1)).all { newText[it].isWhitespace() }
                if (prevLineEmpty) break
                blockStart = prevStart
            }
            var blockEnd = safeLineEnd
            while (blockEnd < newText.length) {
                val nextStart = blockEnd + 1
                val nextEnd = BlockStyleManager.lineEndAt(newText, nextStart)
                val nextLineEmpty = (nextStart until nextEnd).all { newText[it].isWhitespace() }
                if (nextLineEmpty) break
                blockEnd = nextEnd
            }
            val overlapsBlockPassthrough = safeSpans.any { span ->
                span.style is MarkupStyle.Passthrough &&
                    span.start <= blockEnd &&
                    span.end >= blockStart
            }
            if (overlapsBlockPassthrough) return null
            return blockStart until blockEnd
        }

        return lineStart until safeLineEnd
    }

    fun isEditStrictlyInsideCodeFenceBody(
        span: MarkupStyleRange,
        previousText: CharSequence,
        newText: CharSequence,
        changeOrigin: Int,
        rawLengthDifference: Int,
    ): Boolean {
        val style = span.style as? MarkupStyle.Passthrough ?: return false
        val raw = style.rawMarkdown
        if (!raw.startsWith("```") && !raw.startsWith("~~~")) return false
        if (raw.length != span.end - span.start) return false

        val firstNl = raw.indexOf('\n')
        val lastNl = raw.lastIndexOf('\n')
        if (firstNl == -1 || lastNl <= firstNl) return false

        val bodyStartAbs = span.start + firstNl + 1
        val bodyEndAbs = span.start + lastNl
        val editEndPrev = if (rawLengthDifference < 0) changeOrigin - rawLengthDifference else changeOrigin
        if (changeOrigin < bodyStartAbs || editEndPrev > bodyEndAbs) return false

        val editEndNew = (if (rawLengthDifference > 0) changeOrigin + rawLengthDifference else changeOrigin)
            .coerceAtMost(newText.length)
        val newLineStart = BlockStyleManager.lineStartAt(newText, changeOrigin)
        val newLineEnd = BlockStyleManager.lineEndAt(newText, editEndNew)
        val prevLineStart = BlockStyleManager.lineStartAt(previousText, changeOrigin)
        val prevLineEnd = BlockStyleManager.lineEndAt(previousText, editEndPrev.coerceAtMost(previousText.length))

        return !anyLineStartsWithFence(newText, newLineStart, maxOf(newLineStart, newLineEnd)) &&
            !anyLineStartsWithFence(previousText, prevLineStart, maxOf(prevLineStart, prevLineEnd))
    }

    private fun anyLineStartsWithFence(text: CharSequence, start: Int, end: Int): Boolean {
        var pos = start
        while (pos <= end) {
            var linePos = pos
            while (linePos < end && (text[linePos] == ' ' || text[linePos] == '\t')) {
                linePos++
            }
            if (linePos + 3 <= text.length &&
                ((text[linePos] == '`' && text[linePos + 1] == '`' && text[linePos + 2] == '`') ||
                    (text[linePos] == '~' && text[linePos + 1] == '~' && text[linePos + 2] == '~'))
            ) {
                return true
            }
            val nextNl = text.indexOf('\n', pos)
            if (nextNl == -1 || nextNl >= end) break
            pos = nextNl + 1
        }
        return false
    }

    private fun startsLikeHtmlTagOrAutolink(trimmed: String): Boolean {
        if (trimmed.length < 2 || trimmed[0] != '<') return false
        val next = trimmed[1]
        return next.isLetter() || next == '/' || next == '!' || next == '?'
    }

    fun suppressInlineStylesInRanges(
        spans: List<MarkupStyleRange>,
        suppressors: List<MarkupStyleRange>,
    ): List<MarkupStyleRange> {
        var result = spans
        for (suppressor in suppressors) {
            result = result.flatMap { span ->
                val isSuppressible = span.style in StyleSets.allInline &&
                    span.style !in StyleSets.allHeadings &&
                    span.style !is MarkupStyle.InlineCode
                if (!isSuppressible) {
                    listOf(span)
                } else {
                    SpanManager.subtractRange(span, suppressor.start, suppressor.end)
                }
            }
        }
        return result
    }
}
