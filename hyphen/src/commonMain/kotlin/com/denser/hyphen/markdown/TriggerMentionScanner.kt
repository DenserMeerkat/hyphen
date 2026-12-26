package com.denser.hyphen.markdown

import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.TriggerConfig

internal object TriggerMentionScanner {

    fun scan(
        rawText: String,
        cursorPosition: Int,
        mentionSchemes: Set<String>,
        triggerConfigs: List<TriggerConfig>,
        excludedTriggerRanges: MutableList<IntRange>,
        deletions: MutableList<IntRange>,
        rawSpans: MutableList<MarkupStyleRange>,
        closedStyles: MutableSet<MarkupStyle>,
    ) {
        val sortedConfigs = triggerConfigs.sortedByDescending { it.trigger.length }
        val plainRuns = computePlainLineRuns(rawText, excludedTriggerRanges)
        if (plainRuns.isEmpty()) return

        val claimedInPass = mutableListOf<IntRange>()
        if (mentionSchemes.isNotEmpty()) {
            for (run in plainRuns) {
                scanSpaceMentionsInRun(
                    rawText = rawText,
                    cursorPosition = cursorPosition,
                    mentionSchemes = mentionSchemes,
                    run = run,
                    excludedTriggerRanges = excludedTriggerRanges,
                    deletions = deletions,
                    rawSpans = rawSpans,
                    closedStyles = closedStyles,
                    claimedOut = claimedInPass,
                )
            }
        }

        val triggerRuns = if (claimedInPass.isEmpty()) {
            plainRuns
        } else {
            computePlainLineRuns(rawText, excludedTriggerRanges + claimedInPass)
        }

        for (run in triggerRuns) {
            scanTriggersInRun(rawText, cursorPosition, run, sortedConfigs, rawSpans)
        }
    }

    private fun scanSpaceMentionsInRun(
        rawText: String,
        cursorPosition: Int,
        mentionSchemes: Set<String>,
        run: IntRange,
        excludedTriggerRanges: MutableList<IntRange>,
        deletions: MutableList<IntRange>,
        rawSpans: MutableList<MarkupStyleRange>,
        closedStyles: MutableSet<MarkupStyle>,
        claimedOut: MutableList<IntRange>,
    ) {
        var pos = run.first
        while (pos <= run.last) {
            val openBracket = rawText.indexOf('[', pos)
            if (openBracket == -1 || openBracket > run.last) break
            val closeBracket = rawText.indexOf("](", openBracket + 1)
            if (closeBracket == -1 || closeBracket > run.last) break
            val closeParen = rawText.indexOf(')', closeBracket + 2)
            if (closeParen == -1 || closeParen > run.last) {
                pos = openBracket + 1
                continue
            }

            val nestedOpen = rawText.indexOf('[', openBracket + 1)
            if (nestedOpen != -1 && nestedOpen < closeBracket) {
                pos = nestedOpen
                continue
            }

            val innerStart = openBracket + 1
            val innerEnd = closeBracket
            val dest = rawText.substring(closeBracket + 2, closeParen)
            if (innerStart < innerEnd) {
                val mention = parseMentionDestination(dest, rawText.substring(innerStart, innerEnd), mentionSchemes)
                if (mention != null) {
                    if (openBracket < innerStart) {
                        deletions += openBracket..(innerStart - 1)
                        excludedTriggerRanges += openBracket until innerStart
                    }
                    if (innerEnd < closeParen + 1) {
                        deletions += innerEnd..closeParen
                        excludedTriggerRanges += innerEnd until (closeParen + 1)
                    }
                    rawSpans += MarkupStyleRange(mention, innerStart, innerEnd)
                    if (cursorPosition == closeParen + 1) closedStyles += mention
                    claimedOut += openBracket..closeParen
                    pos = closeParen + 1
                    continue
                }
            }
            pos = openBracket + 1
        }
    }

    private fun scanTriggersInRun(
        text: String,
        cursorPosition: Int,
        run: IntRange,
        sortedConfigs: List<TriggerConfig>,
        rawSpans: MutableList<MarkupStyleRange>,
    ) {
        var pos = run.first
        while (pos <= run.last) {
            var matchedConfig: TriggerConfig? = null
            var matchEndExclusive = -1
            var capturedId = ""

            for (config in sortedConfigs) {
                val trigger = config.trigger
                if (pos + trigger.length > run.last + 1) continue
                if (!text.startsWith(trigger, pos)) continue

                val shadowedByLonger = sortedConfigs.any { longer ->
                    longer.trigger.length > trigger.length &&
                        longer.trigger.contains(trigger) &&
                        matchesLongerTriggerAt(text, pos, trigger, longer.trigger, run)
                }
                if (shadowedByLonger) continue

                val prevChar = if (pos > 0) text[pos - 1] else null
                if (config.endTrigger.isNullOrEmpty()) {
                    if (prevChar != null && (prevChar.isWordChar() || prevChar == '[')) continue
                    val queryStart = pos + trigger.length
                    if (pos - trigger.length >= run.first && text.startsWith(trigger, pos - trigger.length)) continue
                    if (queryStart + trigger.length <= run.last + 1 && text.startsWith(trigger, queryStart)) continue
                    var queryEnd = queryStart
                    while (queryEnd <= run.last && !text[queryEnd].isWhitespace() && text[queryEnd] != '\u00A0') {
                        queryEnd++
                    }
                    if (queryEnd > queryStart) {
                        matchedConfig = config
                        matchEndExclusive = queryEnd
                        capturedId = text.substring(queryStart, queryEnd)
                        break
                    }
                } else {
                    if (prevChar == '[') continue
                    val endMarker = config.endTrigger
                    val queryStart = pos + trigger.length
                    val closeIdx = text.indexOf(endMarker, queryStart)
                    if (closeIdx != -1 && closeIdx + endMarker.length - 1 <= run.last && closeIdx > queryStart) {
                        matchedConfig = config
                        matchEndExclusive = closeIdx + endMarker.length
                        capturedId = text.substring(queryStart, closeIdx)
                        break
                    }
                }
            }

            if (matchedConfig != null) {
                val isTyping = cursorPosition in pos..matchEndExclusive
                val isFormallyClosed = !matchedConfig.endTrigger.isNullOrEmpty()
                if (!isTyping || isFormallyClosed) {
                    val style = MarkupStyle.Mention(
                        display = text.substring(pos, matchEndExclusive),
                        scheme = matchedConfig.scheme,
                        id = capturedId,
                    )
                    rawSpans += MarkupStyleRange(style, pos, matchEndExclusive)
                }
                pos = matchEndExclusive
            } else {
                pos++
            }
        }
    }

    private fun matchesLongerTriggerAt(
        text: String,
        shortStart: Int,
        shortTrigger: String,
        longerTrigger: String,
        bounds: IntRange,
    ): Boolean {
        var idx = longerTrigger.indexOf(shortTrigger)
        while (idx != -1) {
            val candidateStart = shortStart - idx
            val candidateEnd = candidateStart + longerTrigger.length - 1
            if (candidateStart >= bounds.first &&
                candidateEnd <= bounds.last &&
                text.startsWith(longerTrigger, candidateStart)
            ) {
                return true
            }
            idx = longerTrigger.indexOf(shortTrigger, idx + 1)
        }
        return false
    }

    private fun computePlainLineRuns(
        text: String,
        excluded: List<IntRange>,
    ): List<IntRange> {
        if (text.isEmpty()) return emptyList()
        val sortedExcluded = JetBrainsMarkdownEngine.mergeNonOverlappingRanges(excluded)

        val result = mutableListOf<IntRange>()
        var cursor = 0

        fun emitSplitByNewline(start: Int, endExclusive: Int) {
            var lineStart = start
            while (lineStart < endExclusive) {
                val nl = text.indexOf('\n', lineStart)
                val segEnd = if (nl == -1 || nl >= endExclusive) endExclusive else nl
                if (lineStart < segEnd) {
                    result += lineStart..(segEnd - 1)
                }
                if (nl == -1 || nl >= endExclusive) break
                lineStart = nl + 1
            }
        }

        for (ex in sortedExcluded) {
            if (ex.first > cursor) {
                emitSplitByNewline(cursor, ex.first)
            }
            cursor = maxOf(cursor, ex.last + 1)
        }
        if (cursor < text.length) {
            emitSplitByNewline(cursor, text.length)
        }
        return result
    }

    fun parseMentionDestination(
        dest: String,
        display: String,
        mentionSchemes: Set<String>,
    ): MarkupStyle.Mention? {
        if (mentionSchemes.isEmpty()) return null
        val colonIdx = dest.indexOf(':')
        if (colonIdx <= 0) return null
        val scheme = dest.substring(0, colonIdx)
        val id = dest.substring(colonIdx + 1)
        if (scheme !in mentionSchemes || id.isEmpty()) return null
        return MarkupStyle.Mention(id = id, display = display, scheme = scheme)
    }

    private fun Char.isWordChar(): Boolean = this.isLetterOrDigit() || this == '_'
}
