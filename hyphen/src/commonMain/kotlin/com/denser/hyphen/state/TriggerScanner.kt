package com.denser.hyphen.state

import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.TriggerConfig
import com.denser.hyphen.model.TriggerState

internal object TriggerScanner {

    fun resolveActiveTrigger(
        currentText: CharSequence,
        cursor: Int,
        activeTrigger: TriggerState?,
        triggerConfigs: List<TriggerConfig>,
        spans: List<MarkupStyleRange>,
    ): TriggerState? {
        if (triggerConfigs.isEmpty()) return null
        val sortedConfigs = if (isSortedByLengthDesc(triggerConfigs)) {
            triggerConfigs
        } else {
            triggerConfigs.sortedByDescending { it.trigger.length }
        }

        activeTrigger?.let { trigger ->
            if (cursor < trigger.startIndex) return@let
            if (!startsWithAt(currentText, trigger.startIndex, trigger.config.trigger, cursor)) return@let
            val textFromStart = currentText.substring(trigger.startIndex, cursor)

            val betterConfig = sortedConfigs.find {
                it.trigger.length > trigger.config.trigger.length && textFromStart.startsWith(it.trigger)
            }
            if (betterConfig != null) {
                return TriggerState(betterConfig, trigger.startIndex, textFromStart.removePrefix(betterConfig.trigger))
            }

            val query = textFromStart.removePrefix(trigger.config.trigger)
            val endTrigger = trigger.config.endTrigger
            val terminated = if (endTrigger.isNullOrEmpty()) {
                query.any { it.isWhitespace() || it == '\u00A0' } ||
                    query.startsWith(trigger.config.trigger)
            } else {
                query.contains(endTrigger)
            }
            if (!terminated) {
                return trigger.copy(query = query)
            }
        }

        if (cursor <= 0) return null
        val textLen = currentText.length
        val safeCursor = cursor.coerceAtMost(textLen)

        var wordStart = safeCursor
        while (wordStart > 0) {
            val ch = currentText[wordStart - 1]
            if (ch.isWhitespace() || ch == '\u00A0') break
            wordStart--
        }
        if (wordStart >= safeCursor) return null

        var maxBlockedIdx = wordStart - 1
        for (i in spans.indices) {
            val span = spans[i]
            val style = span.style
            if (style is MarkupStyle.Mention && style.id.isNotEmpty() &&
                span.start < safeCursor && span.end > wordStart
            ) {
                val blockedEnd = minOf(span.end - 1, safeCursor - 1)
                if (blockedEnd > maxBlockedIdx) maxBlockedIdx = blockedEnd
            }
        }
        val minSearchStart = maxBlockedIdx + 1
        if (minSearchStart >= safeCursor) return null

        for (cIdx in sortedConfigs.indices) {
            val config = sortedConfigs[cIdx]
            val trigger = config.trigger
            val triggerLen = trigger.length
            val hasEndTrigger = !config.endTrigger.isNullOrEmpty()
            var searchStart = safeCursor - 1
            while (searchStart >= minSearchStart) {
                if (startsWithAt(currentText, searchStart, trigger, safeCursor)) {
                    if (!hasEndTrigger) {
                        val prevStart = searchStart - triggerLen
                        val nextStart = searchStart + triggerLen
                        val precededBySame = prevStart >= 0 &&
                            startsWithAt(currentText, prevStart, trigger, searchStart)
                        val followedBySame = nextStart + triggerLen <= textLen &&
                            startsWithAt(currentText, nextStart, trigger, textLen)
                        if (precededBySame || followedBySame) {
                            searchStart--
                            continue
                        }
                    }
                    val queryStart = (searchStart + triggerLen).coerceAtMost(safeCursor)
                    val textSinceTrigger = currentText.substring(queryStart, safeCursor)
                    val alreadyClosed = config.endTrigger?.let { textSinceTrigger.contains(it) } ?: false
                    if (!alreadyClosed) {
                        return TriggerState(config, searchStart, textSinceTrigger)
                    }
                }
                searchStart--
            }
        }

        return null
    }

    private fun isSortedByLengthDesc(configs: List<TriggerConfig>): Boolean {
        for (i in 1 until configs.size) {
            if (configs[i].trigger.length > configs[i - 1].trigger.length) return false
        }
        return true
    }

    private fun startsWithAt(
        text: CharSequence,
        start: Int,
        prefix: String,
        limit: Int,
    ): Boolean {
        val len = prefix.length
        if (start < 0 || start + len > limit) return false
        for (i in 0 until len) {
            if (text[start + i] != prefix[i]) return false
        }
        return true
    }
}
