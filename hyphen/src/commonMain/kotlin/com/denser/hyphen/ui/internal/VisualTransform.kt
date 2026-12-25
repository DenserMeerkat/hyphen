package com.denser.hyphen.ui.internal

import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.StyleSets

internal data class VisualEdit(
    val start: Int,
    val end: Int,
    val replacement: String,
) {
    val isHeadingAnchor: Boolean
        get() = start == 0 && end == 0 && replacement == "\u200B"

    val isZeroWidthInsert: Boolean
        get() = start == end && (replacement == "\u200B" || replacement == "\u200E")
}

internal object VisualTransform {

    fun buildEdits(text: CharSequence, spans: List<MarkupStyleRange>): List<VisualEdit> {
        val edits = mutableListOf<VisualEdit>()
        if (spans.any { it.start == 0 && it.style in StyleSets.allHeadings }) {
            edits += VisualEdit(0, 0, "\u200B")
        }
        for (span in spans) {
            when (span.style) {
                is MarkupStyle.CheckboxUnchecked, is MarkupStyle.CheckboxChecked ->
                    edits += VisualEdit(span.start, span.start + 6, "  ")
                is MarkupStyle.Blockquote -> {
                    val next = text.getOrNull(span.start + 1)
                    val prefixLen = if (next == ' ' || next == '\u00A0') 2 else 1
                    edits += VisualEdit(span.start, span.start + prefixLen, "\u200B")
                }
                is MarkupStyle.Mention -> {
                    val first = text.getOrNull(span.start)
                    if (first == '@' || first == '#' || first == '{') {
                        edits += VisualEdit(span.start, span.start, "\u200E")
                    }
                }
                else -> {}
            }
        }
        edits.sortWith(compareBy<VisualEdit> { it.start }.thenByDescending { it.isHeadingAnchor })
        return edits
    }

    fun toVisual(originalOffset: Int, edits: List<VisualEdit>): Int {
        var visualOffset = originalOffset
        for (edit in edits) {
            when {
                edit.isHeadingAnchor -> visualOffset += 1
                edit.start == edit.end -> {
                    if (originalOffset >= edit.start) visualOffset += edit.replacement.length
                }
                edit.replacement == "  " && edit.end - edit.start == 6 -> {
                    if (edit.start < originalOffset) {
                        val chars = (originalOffset - edit.start).coerceAtMost(6)
                        visualOffset -= when {
                            chars >= 6 -> 4
                            chars >= 3 -> chars - 1
                            else -> chars
                        }
                    }
                }
                else -> {
                    if (edit.start < originalOffset) {
                        val prefixLen = edit.end - edit.start
                        val chars = (originalOffset - edit.start).coerceAtMost(prefixLen)
                        visualOffset -= (chars - edit.replacement.length).coerceAtLeast(0)
                    }
                }
            }
        }
        return visualOffset
    }

    fun plainCopiedText(
        text: String,
        spans: List<MarkupStyleRange>,
        start: Int,
        end: Int,
    ): String {
        val edits = buildEdits(text, spans).filterNot { it.isZeroWidthInsert }
        val builder = StringBuilder(end - start)
        var index = start
        for (edit in edits) {
            if (edit.end <= index) continue
            if (edit.start >= end) break
            if (edit.start > index) builder.appendRange(text, index, edit.start)
            builder.append(edit.replacement.filterNot { it == '\u200B' || it == '\u200E' })
            index = edit.end
        }
        if (index < end) builder.appendRange(text, index, end)
        return builder.toString()
    }
}
