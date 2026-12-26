package com.denser.hyphen.state

import com.denser.hyphen.markdown.CodeFenceUtils
import com.denser.hyphen.markdown.isHorizontalRule
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange

/** Snapshot of plain-text and entity counts for a [HyphenTextState]. */
data class HyphenDocumentStats(
    val characterCount: Int,
    val wordCount: Int,
    val lineCount: Int,
    val mentionCount: Int,
    val linkCount: Int,
    val headingCount: Int,
    val checkedCount: Int,
    val uncheckedCount: Int,
)

/** Returns completed mention spans (excluding in-progress trigger drafts), sorted by start. */
fun HyphenTextState.mentions(scheme: String? = null): List<MarkupStyleRange> =
    spans.filter { span ->
        val style = span.style
        style is MarkupStyle.Mention &&
            style.id.isNotEmpty() &&
            (scheme == null || style.scheme == scheme)
    }.sortedBy { it.start }

/** Returns all link spans, sorted by start. */
fun HyphenTextState.links(): List<MarkupStyleRange> =
    spans.filter { it.style is MarkupStyle.Link }.sortedBy { it.start }

/** Returns heading spans whose level (1..6) is in [levels], sorted by start. */
fun HyphenTextState.headings(levels: IntRange = 1..6): List<MarkupStyleRange> =
    spans.filter { span ->
        headingLevel(span.style)?.let { it in levels } == true
    }.sortedBy { it.start }

/** Returns checkbox spans filtered by [checked] (`null` returns both), sorted by start. */
fun HyphenTextState.checkboxes(checked: Boolean? = null): List<MarkupStyleRange> =
    spans.filter { span ->
        when (checked) {
            null -> span.style is MarkupStyle.CheckboxChecked || span.style is MarkupStyle.CheckboxUnchecked
            true -> span.style is MarkupStyle.CheckboxChecked
            false -> span.style is MarkupStyle.CheckboxUnchecked
        }
    }.sortedBy { it.start }

/**
 * Extracts plain text by stripping block prefixes (`- `, `1. `, `> `, `- [ ] `, `- [x] `),
 * code fence marker lines (keeping code body text), and horizontal rules. Inline syntax
 * is already absent from [HyphenTextState.text]. Other passthrough blocks are kept verbatim.
 */
fun HyphenTextState.plainText(): String {
    val raw = text
    if (raw.isEmpty()) return ""
    val allSpans = spans
    if (allSpans.isEmpty()) return raw

    val passthroughs = allSpans
        .filter { it.style is MarkupStyle.Passthrough }
        .sortedBy { it.start }
    val blockSpansByStart = allSpans
        .filter { BlockStyleManager.isBlockStyle(it.style) }
        .groupBy { it.start }

    val out = StringBuilder(raw.length)
    var pos = 0
    var ptIdx = 0

    fun skipRemovedSpan(safeEnd: Int) {
        if (safeEnd < raw.length && raw[safeEnd] == '\n') {
            pos = safeEnd + 1
        } else {
            if (out.isNotEmpty() && out[out.length - 1] == '\n') {
                out.setLength(out.length - 1)
            }
            pos = safeEnd
        }
    }

    while (pos < raw.length) {
        val nextPt = passthroughs.getOrNull(ptIdx)
        if (nextPt != null && nextPt.start <= pos) {
            ptIdx++
            if (nextPt.end <= pos) continue
            val style = nextPt.style as MarkupStyle.Passthrough
            val safeEnd = nextPt.end.coerceIn(pos, raw.length)
            val fenceInfo = CodeFenceUtils.parseOpening(style.rawMarkdown)
            when {
                fenceInfo != null -> {
                    val body = CodeFenceUtils.extractBody(style.rawMarkdown, fenceInfo)
                    if (body.isEmpty()) {
                        skipRemovedSpan(safeEnd)
                    } else {
                        out.append(body)
                        pos = safeEnd
                    }
                }
                isHorizontalRule(style.rawMarkdown) -> skipRemovedSpan(safeEnd)
                else -> {
                    out.appendRange(raw, pos, safeEnd)
                    pos = safeEnd
                }
            }
            continue
        }

        val lineEnd = raw.indexOf('\n', pos).let { if (it == -1) raw.length else it }
        val effectiveEnd = if (nextPt != null && nextPt.start < lineEnd) nextPt.start else lineEnd
        appendLineWithoutBlockPrefix(out, raw, pos, effectiveEnd, blockSpansByStart)
        if (effectiveEnd == lineEnd && lineEnd < raw.length) {
            out.append('\n')
            pos = lineEnd + 1
        } else {
            pos = effectiveEnd
        }
    }

    return out.toString()
}

/** Counts characters in [plainText], excluding `\n`. */
fun HyphenTextState.characterCount(includeWhitespace: Boolean = true): Int =
    countCharacters(plainText(), includeWhitespace)

/** Counts whitespace-delimited words in [plainText]. */
fun HyphenTextState.wordCount(): Int = countWords(plainText())

/** Counts lines in [plainText] (`0` when empty). */
fun HyphenTextState.lineCount(): Int = countLines(plainText())

/** Computes plain-text and entity counts in a single pass. */
fun HyphenTextState.documentStats(): HyphenDocumentStats {
    val plain = plainText()
    var mentionCount = 0
    var linkCount = 0
    var headingCount = 0
    var checkedCount = 0
    var uncheckedCount = 0
    for (span in spans) {
        when (val style = span.style) {
            is MarkupStyle.Mention -> if (style.id.isNotEmpty()) mentionCount++
            is MarkupStyle.Link -> linkCount++
            is MarkupStyle.H1, is MarkupStyle.H2, is MarkupStyle.H3,
            is MarkupStyle.H4, is MarkupStyle.H5, is MarkupStyle.H6 -> headingCount++
            is MarkupStyle.CheckboxChecked -> checkedCount++
            is MarkupStyle.CheckboxUnchecked -> uncheckedCount++
            else -> {}
        }
    }
    return HyphenDocumentStats(
        characterCount = countCharacters(plain, includeWhitespace = true),
        wordCount = countWords(plain),
        lineCount = countLines(plain),
        mentionCount = mentionCount,
        linkCount = linkCount,
        headingCount = headingCount,
        checkedCount = checkedCount,
        uncheckedCount = uncheckedCount,
    )
}

private fun appendLineWithoutBlockPrefix(
    out: StringBuilder,
    raw: String,
    lineStart: Int,
    lineEnd: Int,
    blockSpansByStart: Map<Int, List<MarkupStyleRange>>,
) {
    val lineStartSpans = blockSpansByStart[lineStart]
    if (lineStartSpans != null && lineStartSpans.any { it.style is MarkupStyle.Blockquote }) {
        val prefixLen = BlockStyleManager.matchBlockquotePrefixLength(raw.substring(lineStart, lineEnd))
        if (prefixLen > 0) {
            out.appendRange(raw, lineStart + prefixLen, lineEnd)
            return
        }
    }

    val indent = BlockStyleManager.leadingIndentLength(raw, lineStart, lineEnd)
    val contentStart = lineStart + indent
    val unindented = raw.substring(contentStart, lineEnd)

    val checkboxSpans = blockSpansByStart[contentStart]
    val checkboxPrefix = when {
        checkboxSpans?.any { it.style is MarkupStyle.CheckboxChecked } == true ->
            BlockStyleManager.matchCheckboxCheckedPrefixLength(unindented)
        checkboxSpans?.any { it.style is MarkupStyle.CheckboxUnchecked } == true ->
            BlockStyleManager.matchCheckboxUncheckedPrefixLength(unindented)
        else -> 0
    }
    if (checkboxPrefix > 0) {
        out.appendRange(raw, lineStart, contentStart)
        out.appendRange(raw, contentStart + checkboxPrefix, lineEnd)
        return
    }

    if (lineStartSpans != null) {
        val listPrefix = when {
            lineStartSpans.any { it.style is MarkupStyle.OrderedList } ->
                BlockStyleManager.matchOrderedPrefixLength(unindented)
            lineStartSpans.any { it.style is MarkupStyle.BulletList } ->
                BlockStyleManager.matchBulletPrefixLength(unindented)
            else -> 0
        }
        if (listPrefix > 0) {
            out.appendRange(raw, lineStart, contentStart)
            out.appendRange(raw, contentStart + listPrefix, lineEnd)
            return
        }
    }

    out.appendRange(raw, lineStart, lineEnd)
}

private fun headingLevel(style: MarkupStyle): Int? = when (style) {
    MarkupStyle.H1 -> 1
    MarkupStyle.H2 -> 2
    MarkupStyle.H3 -> 3
    MarkupStyle.H4 -> 4
    MarkupStyle.H5 -> 5
    MarkupStyle.H6 -> 6
    else -> null
}

private fun countCharacters(plain: String, includeWhitespace: Boolean): Int =
    if (includeWhitespace) plain.count { it != '\n' }
    else plain.count { !it.isWhitespace() }

private fun countWords(plain: String): Int {
    var count = 0
    var inWord = false
    for (ch in plain) {
        if (ch.isWhitespace()) {
            inWord = false
        } else if (!inWord) {
            count++
            inWord = true
        }
    }
    return count
}

private fun countLines(plain: String): Int =
    if (plain.isEmpty()) 0 else plain.count { it == '\n' } + 1
