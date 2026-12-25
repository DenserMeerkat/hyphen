package com.denser.hyphen.markdown

/** Parsed fence metadata with [openingLineEnd] and [closingLineStart] relative to the slice start. */
internal data class CodeFenceInfo(
    val indent: String,
    val markerChar: Char,
    val markerLength: Int,
    val language: String,
    val openingLineEnd: Int,
    val closingLineStart: Int?,
) {
    val marker: String get() = markerChar.toString().repeat(markerLength)
}

internal object CodeFenceUtils {

    private val PlainTextLanguages = setOf("", "plain", "text", "txt", "plaintext", "none")

    fun isPlainTextLanguage(language: String): Boolean =
        language.trim().lowercase() in PlainTextLanguages

    fun parseOpening(text: String, start: Int = 0, end: Int = text.length): CodeFenceInfo? {
        if (start >= end) return null
        val firstNl = text.indexOf('\n', start).let { if (it == -1 || it >= end) end else it }
        var pos = start
        while (pos < firstNl && (text[pos] == ' ' || text[pos] == '\t')) {
            pos++
        }
        if (pos >= firstNl) return null
        val markerChar = text[pos]
        if (markerChar != '`' && markerChar != '~') return null

        var markerEnd = pos
        while (markerEnd < firstNl && text[markerEnd] == markerChar) {
            markerEnd++
        }
        val markerLength = markerEnd - pos
        if (markerLength < 3) return null

        val afterMarker = text.substring(markerEnd, firstNl)
        if (markerChar == '`' && afterMarker.indexOf('`') != -1) return null

        val trimmedInfo = afterMarker.trim()
        val language = trimmedInfo.takeWhile { !it.isWhitespace() }

        var closingLineStart: Int? = null
        if (firstNl < end) {
            val lastNl = text.lastIndexOf('\n', end - 1)
            if (lastNl >= firstNl) {
                val tailStart = lastNl + 1
                var p = tailStart
                while (p < end && (text[p] == ' ' || text[p] == '\t')) p++
                var runEnd = p
                while (runEnd < end && text[runEnd] == markerChar) runEnd++
                val isOnlyClosing = runEnd - p >= markerLength &&
                    (runEnd until end).all { text[it] == ' ' || text[it] == '\t' }
                if (isOnlyClosing) closingLineStart = tailStart
            }
        }

        return CodeFenceInfo(
            indent = text.substring(start, pos),
            markerChar = markerChar,
            markerLength = markerLength,
            language = language,
            openingLineEnd = firstNl,
            closingLineStart = closingLineStart,
        )
    }

    fun replaceLanguage(rawMarkdown: String, newLanguage: String): String? {
        val info = parseOpening(rawMarkdown) ?: return null
        val normalized = newLanguage.trim().let { if (it.equals("plain", ignoreCase = true)) "" else it }
        val newOpening = "${info.indent}${info.marker}$normalized"
        return newOpening + rawMarkdown.substring(info.openingLineEnd)
    }

    /** Returns `true` when closed fence markers should hide at rest (multiline, picker enabled, closed). */
    fun shouldHideFence(info: CodeFenceInfo, showLanguagePicker: Boolean, isSingleLine: Boolean): Boolean =
        !isSingleLine && showLanguagePicker && info.closingLineStart != null

    /** Inclusive check covering the entire opening line up to (and before) its trailing `\n`. */
    fun isOpeningLineTouched(spanStart: Int, info: CodeFenceInfo, selMin: Int, selMax: Int): Boolean =
        selMax >= spanStart && selMin <= spanStart + info.openingLineEnd

    /** Inclusive check covering the closing fence line from its start through `spanEnd`. */
    fun isClosingLineTouched(spanStart: Int, spanEnd: Int, info: CodeFenceInfo, selMin: Int, selMax: Int): Boolean {
        val closeRel = info.closingLineStart ?: return false
        return selMax >= spanStart + closeRel && selMin <= spanEnd
    }

    /** Returns the body range excluding opening/closing fence lines and their adjacent line breaks. */
    fun extractBodyRange(rawMarkdown: String, info: CodeFenceInfo): IntRange {
        val bodyStart = (info.openingLineEnd + 1).coerceAtMost(rawMarkdown.length)
        val bodyEnd = (info.closingLineStart ?: rawMarkdown.length).let {
            if (it > bodyStart && rawMarkdown[it - 1] == '\n') it - 1 else it
        }.coerceAtLeast(bodyStart)
        return bodyStart until bodyEnd
    }

    fun extractBody(rawMarkdown: String, info: CodeFenceInfo): String {
        val range = extractBodyRange(rawMarkdown, info)
        return if (range.isEmpty()) "" else rawMarkdown.substring(range.first, range.last + 1)
    }
}
