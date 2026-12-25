package com.denser.hyphen.markdown

import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.TriggerConfig

internal object MarkdownProcessor {

    data class ProcessResult(
        val cleanText: String,
        val newSpans: List<MarkupStyleRange>,
        val newCursorPosition: Int,
        val explicitlyClosedStyles: Set<MarkupStyle> = emptySet(),
        val rawDeletions: List<IntRange> = emptyList(),
    ) {
        fun mapRawToClean(rawOffset: Int): Int =
            MarkdownProcessor.mapRawToClean(rawOffset, rawDeletions, cleanText.length)
    }

    fun process(
        rawText: String,
        cursorPosition: Int = 0,
        triggerConfigs: List<TriggerConfig> = emptyList(),
        parseRange: IntRange? = null,
    ): ProcessResult? = JetBrainsMarkdownEngine.process(rawText, cursorPosition, triggerConfigs, parseRange)

    internal fun mapRawToClean(
        rawOffset: Int,
        deletions: List<IntRange>,
        cleanLength: Int,
    ): Int {
        var removed = 0
        for (del in deletions) {
            val start = del.first
            val endExcl = del.last + 1
            if (rawOffset <= start) break
            if (rawOffset < endExcl) return (start - removed).coerceIn(0, cleanLength)
            removed += endExcl - start
        }
        return (rawOffset - removed).coerceIn(0, cleanLength)
    }
}
