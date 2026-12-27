package com.denser.hyphen.markdown

import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.StyleSets

object MarkdownSerializer {
    private data class Insertion(
        val index: Int,
        val symbol: String,
        val isClosing: Boolean,
        val priority: Int
    )

    private fun getStylePriority(style: MarkupStyle): Int = when (style) {
        is MarkupStyle.H1, is MarkupStyle.H2, is MarkupStyle.H3,
        is MarkupStyle.H4, is MarkupStyle.H5, is MarkupStyle.H6 -> 10
        is MarkupStyle.Bold -> 20
        is MarkupStyle.Italic -> 30
        is MarkupStyle.Strikethrough, is MarkupStyle.Underline, is MarkupStyle.Highlight -> 40
        is MarkupStyle.Link, is MarkupStyle.Mention -> 50
        is MarkupStyle.InlineCode -> 100
        else -> 200
    }

    fun serialize(text: String, spans: List<MarkupStyleRange>, start: Int, end: Int): String {
        if (start >= end) return ""

        val safeStart = start.coerceIn(0, text.length)
        val safeEnd = end.coerceIn(safeStart, text.length)
        val selectedText = text.substring(safeStart, safeEnd)

        val selectedSpans = spans.mapNotNull { span ->
            val intersectStart = maxOf(safeStart, span.start)
            val intersectEnd = minOf(safeEnd, span.end)

            if (intersectStart < intersectEnd) {
                MarkupStyleRange(
                    style = span.style,
                    start = intersectStart - safeStart,
                    end = intersectEnd - safeStart
                )
            } else null
        }

        return serialize(selectedText, selectedSpans)
    }

    fun serialize(text: String, spans: List<MarkupStyleRange>): String {
        val passthroughSpans = spans
            .filter { it.style is MarkupStyle.Passthrough }
            .sortedBy { it.start }

        val base: CharSequence = if (passthroughSpans.isEmpty()) {
            text
        } else {
            val sb = StringBuilder(text.length)
            var pos = 0
            for (pSpan in passthroughSpans) {
                val style = pSpan.style as MarkupStyle.Passthrough
                val safeStart = pSpan.start.coerceIn(0, text.length)
                val safeEnd = pSpan.end.coerceIn(safeStart, text.length)
                if (safeStart < pos) continue
                if (safeStart > pos) sb.appendRange(text, pos, safeStart)
                sb.append(style.rawMarkdown)
                pos = safeEnd
            }
            if (pos < text.length) sb.appendRange(text, pos, text.length)
            sb
        }

        val insertions = mutableListOf<Insertion>()

        for (span in spans) {
            val safeSpanStart = span.start.coerceIn(0, text.length)
            val safeSpanEnd = span.end.coerceIn(safeSpanStart, text.length)
            val innerText = text.substring(safeSpanStart, safeSpanEnd)

            var startSymbol: String? = null
            var endSymbol: String? = null

            when (val style = span.style) {
                is MarkupStyle.Bold -> {
                    startSymbol = "**"
                    endSymbol = "**"
                }
                is MarkupStyle.Italic -> {
                    startSymbol = "*"
                    endSymbol = "*"
                }
                is MarkupStyle.Underline -> {
                    startSymbol = "<u>"
                    endSymbol = "</u>"
                }
                is MarkupStyle.Strikethrough -> {
                    startSymbol = "~~"
                    endSymbol = "~~"
                }
                is MarkupStyle.Highlight -> {
                    startSymbol = "=="
                    endSymbol = "=="
                }
                is MarkupStyle.InlineCode -> {
                    val fence = inlineCodeFence(innerText)
                    val needsPad = fence.length > 1 && (
                        innerText.startsWith('`') ||
                            innerText.endsWith('`') ||
                            (innerText.startsWith(' ') && innerText.endsWith(' ') && innerText.any { it != ' ' })
                    )
                    startSymbol = if (needsPad) "$fence " else fence
                    endSymbol = if (needsPad) " $fence" else fence
                }
                is MarkupStyle.H1 -> startSymbol = "# "
                is MarkupStyle.H2 -> startSymbol = "## "
                is MarkupStyle.H3 -> startSymbol = "### "
                is MarkupStyle.H4 -> startSymbol = "#### "
                is MarkupStyle.H5 -> startSymbol = "##### "
                is MarkupStyle.H6 -> startSymbol = "###### "
                is MarkupStyle.Link -> {
                    if (innerText != style.url || !isBareAutolinkUrl(style.url)) {
                        startSymbol = "["
                        endSymbol = "](${style.url})"
                    }
                }
                is MarkupStyle.Mention -> {
                    startSymbol = "["
                    endSymbol = if (style.id.any { it.isWhitespace() }) {
                        "](<${style.scheme}:${style.id}>)"
                    } else {
                        "](${style.scheme}:${style.id})"
                    }
                }
                else -> {}
            }

            if (startSymbol != null) {
                val priority = getStylePriority(span.style)
                insertions.add(Insertion(span.start, startSymbol, isClosing = false, priority))
                if (!endSymbol.isNullOrEmpty()) {
                    insertions.add(Insertion(span.end, endSymbol, isClosing = true, priority))
                }
            }
        }

        if (insertions.isEmpty()) {
            return if (base is String) base else base.toString()
        }

        insertions.sortWith(Comparator { a, b ->
            if (a.index != b.index) {
                a.index.compareTo(b.index)
            } else if (a.isClosing != b.isClosing) {
                b.isClosing.compareTo(a.isClosing)
            } else if (a.isClosing) {
                b.priority.compareTo(a.priority)
            } else {
                a.priority.compareTo(b.priority)
            }
        })

        var extraChars = 0
        for (i in insertions.indices) {
            extraChars += insertions[i].symbol.length
        }
        val baseLen = base.length
        val out = StringBuilder(baseLen + extraChars)
        var pos = 0
        for (i in insertions.indices) {
            val insertion = insertions[i]
            val safeIndex = insertion.index.coerceIn(0, baseLen)
            if (safeIndex > pos) {
                out.appendRange(base, pos, safeIndex)
                pos = safeIndex
            }
            out.append(insertion.symbol)
        }
        if (pos < baseLen) {
            out.appendRange(base, pos, baseLen)
        }

        return out.toString()
    }

    private fun inlineCodeFence(content: String): String {
        var maxRun = 0
        var currentRun = 0
        for (ch in content) {
            if (ch == '`') {
                currentRun++
                if (currentRun > maxRun) maxRun = currentRun
            } else {
                currentRun = 0
            }
        }
        return "`".repeat(maxRun + 1)
    }

    private fun isBareAutolinkUrl(url: String): Boolean =
        (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) &&
            url.none { it.isWhitespace() }
}
