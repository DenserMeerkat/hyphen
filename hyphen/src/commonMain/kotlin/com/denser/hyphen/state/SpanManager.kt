package com.denser.hyphen.state

import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.StyleSets

internal object SpanManager {

    fun shiftSpans(
        currentSpans: List<MarkupStyleRange>,
        changeStart: Int,
        lengthDifference: Int,
        push: Boolean = false
    ): List<MarkupStyleRange> {
        if (lengthDifference == 0) return currentSpans
        val deleteEnd = if (lengthDifference < 0) changeStart - lengthDifference else changeStart

        return currentSpans.mapNotNull { span ->
            val isAtomic = span.style is MarkupStyle.Mention || span.style is MarkupStyle.Link ||
                           span.style is MarkupStyle.Passthrough
            
            when {
                changeStart > span.end || (changeStart == span.end && (isAtomic || !push)) -> span
                changeStart < span.start || (changeStart == span.start && ((isAtomic && lengthDifference > 0) || push)) -> {
                    if (lengthDifference < 0 && changeStart < span.start && deleteEnd > span.start) {
                        val newEnd = (span.end + lengthDifference).coerceAtLeast(changeStart)
                        if (changeStart == newEnd) null else span.copy(start = changeStart, end = newEnd)
                    } else {
                        val newStart = (span.start + lengthDifference).coerceAtLeast(0)
                        val newEnd = (span.end + lengthDifference).coerceAtLeast(newStart)
                        if (newStart == newEnd) null else span.copy(start = newStart, end = newEnd)
                    }
                }
                else -> {
                    val newEnd = if (lengthDifference < 0 && deleteEnd > span.end) {
                        changeStart
                    } else {
                        span.end + lengthDifference
                    }.coerceAtLeast(span.start)
                    if (span.start == newEnd) null else span.copy(end = newEnd)
                }
            }
        }
    }

    fun mergeSpans(
        existing: List<MarkupStyleRange>,
        markdown: List<MarkupStyleRange>
    ): List<MarkupStyleRange> {
        val inlineMarkdownKeys = markdown
            .filter { !BlockStyleManager.isBlockStyle(it.style) }
            .map { Triple(it.style::class, it.start, it.end) }
            .toHashSet()

        val replaceableNewRanges = markdown.filter {
            it.style is MarkupStyle.Link ||
                it.style is MarkupStyle.InlineCode ||
                it.style is MarkupStyle.Passthrough
        }

        val keptExisting = existing.filter { span ->
            if (BlockStyleManager.isBlockStyle(span.style)) return@filter false
            if (Triple(span.style::class, span.start, span.end) in inlineMarkdownKeys) return@filter false
            val replacedByOverlap = replaceableNewRanges.any { newer ->
                newer.style::class == span.style::class &&
                    span.start < newer.end &&
                    newer.start < span.end
            }
            !replacedByOverlap
        }
        return keptExisting + markdown
    }

    fun consolidateSpans(spans: List<MarkupStyleRange>): List<MarkupStyleRange> {
        val consolidated = mutableListOf<MarkupStyleRange>()
        consolidated.addAll(spans.filter { BlockStyleManager.isBlockStyle(it.style) })

        val inlineSpans = spans.filter { !BlockStyleManager.isBlockStyle(it.style) }

        inlineSpans.groupBy { it.style }.forEach { (style, styleSpans) ->
            val sorted = styleSpans.filter { it.start < it.end }.sortedBy { it.start }
            if (sorted.isEmpty()) return@forEach

            val isAtomic = style is MarkupStyle.Mention || style is MarkupStyle.Link || 
                          style is MarkupStyle.CheckboxChecked || style is MarkupStyle.CheckboxUnchecked ||
                          style is MarkupStyle.Passthrough
            
            if (isAtomic) {
                consolidated.addAll(sorted.distinctBy { Triple(it.start, it.end, it.style) })
                return@forEach
            }

            var currentStart = sorted[0].start
            var currentEnd = sorted[0].end

            for (i in 1 until sorted.size) {
                val span = sorted[i]
                if (span.start <= currentEnd) {
                    currentEnd = maxOf(currentEnd, span.end)
                } else {
                    consolidated.add(MarkupStyleRange(style, currentStart, currentEnd))
                    currentStart = span.start
                    currentEnd = span.end
                }
            }
            consolidated.add(MarkupStyleRange(style, currentStart, currentEnd))
        }
        return consolidated
    }

    fun toggleStyle(
        currentSpans: List<MarkupStyleRange>,
        style: MarkupStyle,
        start: Int,
        end: Int
    ): List<MarkupStyleRange> {
        val fullyEncloses = currentSpans.any { it.style == style && it.start <= start && it.end >= end }
        val newSpans = if (fullyEncloses) {
            currentSpans.flatMap { span ->
                if (span.style == style && span.start < end && span.end > start) {
                    subtractRange(span, start, end)
                } else {
                    listOf(span)
                }
            }
        } else {
            currentSpans + MarkupStyleRange(style, start, end)
        }
        return consolidateSpans(newSpans)
    }

    fun applyTypingOverrides(
        currentSpans: List<MarkupStyleRange>,
        activeStyles: List<MarkupStyle>,
        changeOrigin: Int,
        insertEnd: Int
    ): List<MarkupStyleRange> {
        val inactiveStyles = StyleSets.allInline.filter { it !in activeStyles }.toHashSet()
        val updated = currentSpans.flatMap { span ->
            if (span.style in inactiveStyles && span.start < insertEnd && span.end > changeOrigin) {
                subtractRange(span, changeOrigin, insertEnd)
            } else {
                listOf(span)
            }
        }
        return updated + activeStyles.map { MarkupStyleRange(it, changeOrigin, insertEnd) }
    }

    fun subtractRange(span: MarkupStyleRange, start: Int, end: Int): List<MarkupStyleRange> = when {
        span.end <= start || span.start >= end -> listOf(span)
        span.start >= start && span.end <= end -> emptyList()
        span.start < start && span.end > end -> listOf(
            span.copy(end = start),
            span.copy(start = end),
        )
        span.start < start -> listOf(span.copy(end = start))
        else -> listOf(span.copy(start = end))
    }

    fun spliceRange(
        spans: List<MarkupStyleRange>,
        removeStart: Int,
        removeEnd: Int,
        insertedLength: Int,
        push: Boolean = false,
    ): List<MarkupStyleRange> {
        val withoutDeleted = if (removeEnd > removeStart) {
            shiftSpans(spans, removeStart, -(removeEnd - removeStart))
        } else {
            spans
        }
        return shiftSpans(withoutDeleted, removeStart, insertedLength, push)
    }

    fun resolveChangeOrigin(cursorPosition: Int, lengthDifference: Int, textLength: Int): Int {
        val origin = if (lengthDifference > 0) cursorPosition - lengthDifference else cursorPosition
        return origin.coerceIn(0, textLength)
    }
}