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
        val sortedConfigs = triggerConfigs.sortedByDescending { it.trigger.length }

        activeTrigger?.let { trigger ->
            if (cursor < trigger.startIndex) return@let
            val textFromStart = currentText.substring(trigger.startIndex, cursor)
            if (!textFromStart.startsWith(trigger.config.trigger)) return@let

            val betterConfig = sortedConfigs.find {
                it.trigger.length > trigger.config.trigger.length && textFromStart.startsWith(it.trigger)
            }
            if (betterConfig != null) {
                return TriggerState(betterConfig, trigger.startIndex, textFromStart.removePrefix(betterConfig.trigger))
            }

            val query = textFromStart.removePrefix(trigger.config.trigger)
            val endTrigger = trigger.config.endTrigger
            val terminated = if (endTrigger == null) {
                query.any { it.isWhitespace() || it == '\u00A0' }
            } else {
                query.contains(endTrigger)
            }
            if (!terminated) {
                return trigger.copy(query = query)
            }
        }

        sortedConfigs.forEach { config ->
            var searchStart = cursor - 1
            while (searchStart >= 0) {
                val char = currentText[searchStart]
                if (char.isWhitespace() || char == '\n' || char == '\u00A0') break

                val insideCompletedMention = spans.any {
                    it.style is MarkupStyle.Mention &&
                        it.style.id.isNotEmpty() &&
                        searchStart >= it.start &&
                        searchStart < it.end
                }
                if (insideCompletedMention) break

                val candidateEnd = (searchStart + config.trigger.length).coerceAtMost(currentText.length)
                if (currentText.substring(searchStart, candidateEnd) == config.trigger) {
                    val textSinceTrigger = currentText.substring(searchStart + config.trigger.length, cursor)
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
}
