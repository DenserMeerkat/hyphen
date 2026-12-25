package com.denser.hyphen.state

import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.StyleSets

internal object SmartParseRange {

    fun compute(
        previousText: String,
        newText: String,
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
        val touchesFenceOrTableOrHtml = trimmedNew.startsWith("```") ||
            trimmedNew.startsWith("~~~") ||
            trimmedPrev.startsWith("```") ||
            trimmedPrev.startsWith("~~~") ||
            trimmedNew.startsWith("|") ||
            trimmedPrev.startsWith("|") ||
            editedLine.contains('<') ||
            editedLine.contains('>') ||
            prevLine.contains('<') ||
            prevLine.contains('>')

        if (touchesFenceOrTableOrHtml) return null

        val overlapsPassthrough = safeSpans.any { span ->
            span.style is MarkupStyle.Passthrough &&
                span.start <= editEnd &&
                span.end >= changeOrigin
        }
        if (overlapsPassthrough) return null

        if (isNewlineInsertion || deletedNewlines) {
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
