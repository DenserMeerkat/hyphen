package com.denser.hyphen.ui.internal

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.em
import com.denser.hyphen.markdown.CodeFenceInfo
import com.denser.hyphen.markdown.CodeFenceUtils
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.state.BlockStyleManager
import com.denser.hyphen.state.HyphenTextState
import com.denser.hyphen.ui.code.CodeHighlight
import com.denser.hyphen.ui.code.CodeHighlighter
import com.denser.hyphen.ui.interaction.PassthroughKind
import com.denser.hyphen.ui.interaction.classifyPassthrough
import com.denser.hyphen.ui.style.HyphenStyleConfig
import com.denser.hyphen.ui.style.PillStyle

/**
 * Applies visual markdown edits, span styles, syntax highlighting, and background painters.
 *
 * Intentionally emits no `ParagraphStyle` slices: in Compose Multiplatform `1.10.1` (Skiko),
 * `lineHeight = 0.sp` triggers `HeightMode.DISABLE_ALL` (Google issue `241426911`), turning
 * boundary newlines into full blank lines and collapsing cursor height.
 *
 * Closed code fence markers and horizontal rules are hidden with `Color.Transparent` rather than
 * removed in `VisualTransform`, keeping `OffsetMapping`, drag selection, and IME state invariant
 * when lines reveal on cursor/selection entry.
 */
@Stable
internal class HyphenOutputTransformation(
    private val state: HyphenTextState,
    private val painterHolder: SpanPainterHolder,
    initialStyleConfig: HyphenStyleConfig,
    initialSingleLine: Boolean,
) : OutputTransformation {

    var styleConfig by mutableStateOf(initialStyleConfig)
    var isSingleLine by mutableStateOf(initialSingleLine)

    private data class HighlightCacheKey(val language: String, val code: String)
    private val highlightCache = LinkedHashMap<HighlightCacheKey, List<CodeHighlight>>()
    private var lastHighlighter: CodeHighlighter? = null

    override fun TextFieldBuffer.transformOutput() {
        val cfg = styleConfig
        val singleLine = isSingleLine
        val spans = state.spans
        val highlighter = cfg.code.highlighter
        if (highlighter !== lastHighlighter) {
            highlightCache.clear()
            lastHighlighter = highlighter
        }
        val activeHighlightKeys = if (!singleLine && highlighter != null) HashSet<HighlightCacheKey>() else null

        val sourceText = state.textFieldState.text.toString()
        val visualEdits = VisualTransform.buildEdits(sourceText, spans, cfg.lists.bullet.marker)
        val visualIndex = VisualTransform.VisualOffsetIndex(visualEdits)
        applyVisualEdits(visualEdits)

        val currentTextSeq = asCharSequence()
        val textLen = currentTextSeq.length

        val selection = if (needsSelectionForReveal(spans, cfg, singleLine)) state.selection else null
        val selMin = selection?.let { minOf(it.start, it.end) } ?: -1
        val selMax = selection?.let { maxOf(it.start, it.end) } ?: -1

        val codeCardPainters = mutableListOf<HyphenSpanPainter>()
        val quoteIntervals = mutableListOf<Pair<Int, Int>>()
        val pillPainters = mutableListOf<HyphenSpanPainter>()
        val dividerPainters = mutableListOf<HyphenSpanPainter>()

        fun applyWithPill(style: SpanStyle, pill: PillStyle?, start: Int, end: Int) {
            addStyle(if (pill != null) style.withoutBackground() else style, start, end)
            if (pill != null) {
                pillPainters += RoundedCornerSpanPainter(
                    range = TextRange(start, end),
                    backgroundColor = pill.backgroundColor,
                    cornerRadius = pill.cornerRadius,
                    horizontalPadding = pill.horizontalPadding,
                    verticalPadding = pill.verticalPadding,
                    fullParagraph = false,
                )
            }
        }

        fun styleCodeFence(span: MarkupStyleRange, rawMarkdown: String, visualStart: Int, visualEnd: Int) {
            addStyle(cfg.code.blockStyle, visualStart, visualEnd)
            val info = CodeFenceUtils.parseOpening(rawMarkdown)
            if (info != null) {
                val hide = CodeFenceUtils.shouldHideFence(info, cfg.code.showLanguagePicker, singleLine)
                val openColor = if (hide && !CodeFenceUtils.isOpeningLineTouched(span.start, info, selMin, selMax)) {
                    Color.Transparent
                } else cfg.code.fenceMarkerColor
                val openEnd = (visualStart + info.openingLineEnd).coerceIn(visualStart, visualEnd)
                if (visualStart < openEnd) addStyle(SpanStyle(color = openColor), visualStart, openEnd)

                info.closingLineStart?.let { closeRel ->
                    val closeColor = if (hide && !CodeFenceUtils.isClosingLineTouched(span.start, span.end, info, selMin, selMax)) {
                        Color.Transparent
                    } else cfg.code.fenceMarkerColor
                    val closeStart = (visualStart + closeRel).coerceIn(visualStart, visualEnd)
                    if (closeStart < visualEnd) addStyle(SpanStyle(color = closeColor), closeStart, visualEnd)
                }

                if (!singleLine && highlighter != null && !CodeFenceUtils.isPlainTextLanguage(info.language)) {
                    applySyntaxHighlights(span.start, rawMarkdown, info, textLen, visualIndex, highlighter, activeHighlightKeys)
                }
            }
            if (!singleLine && cfg.code.blockBackground != Color.Transparent) {
                codeCardPainters += RoundedCornerSpanPainter(
                    range = TextRange(visualStart, visualEnd),
                    backgroundColor = cfg.code.blockBackground,
                    cornerRadius = cfg.code.blockCornerRadius,
                    horizontalPadding = CodeCardHorizontalPadding,
                    verticalPadding = CodeCardVerticalPadding,
                    fullParagraph = true,
                )
            }
        }

        for (span in spans) {
            val visualStart = visualIndex.toVisual(span.start).coerceIn(0, textLen)
            val visualEnd = visualIndex.toVisual(span.end).coerceIn(0, textLen)
            if (visualStart >= visualEnd) continue

            when (val style = span.style) {
                is MarkupStyle.Bold -> addStyle(cfg.inline.bold, visualStart, visualEnd)
                is MarkupStyle.Italic -> addStyle(cfg.inline.italic, visualStart, visualEnd)
                is MarkupStyle.Underline -> addStyle(cfg.inline.underline, visualStart, visualEnd)
                is MarkupStyle.Strikethrough -> addStyle(cfg.inline.strikethrough, visualStart, visualEnd)
                is MarkupStyle.Highlight -> applyWithPill(cfg.inline.highlight, cfg.inline.highlightPill, visualStart, visualEnd)
                is MarkupStyle.InlineCode -> applyWithPill(cfg.code.inlineStyle, cfg.code.inlinePill, visualStart, visualEnd)
                is MarkupStyle.Link -> addStyle(cfg.link, visualStart, visualEnd)

                is MarkupStyle.Mention -> {
                    val textSpan = cfg.mentions.byScheme[style.scheme] ?: cfg.mentions.default
                    val pill = if (cfg.mentions.pillsByScheme.containsKey(style.scheme)) {
                        cfg.mentions.pillsByScheme[style.scheme]
                    } else {
                        cfg.mentions.defaultPill
                    }
                    applyWithPill(textSpan, pill, visualStart, visualEnd)
                }

                is MarkupStyle.Blockquote -> {
                    addStyle(cfg.blockquote.textStyle, visualStart, visualEnd)
                    if (!singleLine) quoteIntervals += visualStart to visualEnd
                }

                is MarkupStyle.BulletList -> {
                    val lineText = currentTextSeq.substring(visualStart, visualEnd)
                    val prefixLen = (BlockStyleManager.leadingIndentLength(lineText) + 2).coerceAtMost(lineText.length)
                    val prefixEnd = (visualStart + prefixLen).coerceAtMost(visualEnd)
                    cfg.lists.bullet.prefixStyle?.let { addStyle(it, visualStart, prefixEnd) }
                    cfg.lists.bullet.contentStyle?.let { addStyle(it, prefixEnd, visualEnd) }
                }

                is MarkupStyle.OrderedList -> {
                    val lineText = currentTextSeq.substring(visualStart, visualEnd)
                    val leadingSpaces = BlockStyleManager.leadingIndentLength(lineText)
                    val dotIndex = lineText.indexOf('.', leadingSpaces)
                    val prefixLen = if (dotIndex != -1) (dotIndex + 2).coerceAtMost(lineText.length) else (leadingSpaces + 3).coerceAtMost(lineText.length)
                    val prefixEnd = (visualStart + prefixLen).coerceAtMost(visualEnd)
                    cfg.lists.ordered.prefixStyle?.let { addStyle(it, visualStart, prefixEnd) }
                    cfg.lists.ordered.contentStyle?.let { addStyle(it, prefixEnd, visualEnd) }
                }

                is MarkupStyle.CheckboxUnchecked, is MarkupStyle.CheckboxChecked -> {
                    val slotEnd = (visualStart + 2).coerceAtMost(visualEnd)
                    addStyle(SpanStyle(letterSpacing = 0.8.em), visualStart, slotEnd)
                    val labelStyle = if (style is MarkupStyle.CheckboxChecked) cfg.lists.checkbox.checkedText else cfg.lists.checkbox.uncheckedText
                    labelStyle?.let { addStyle(it, slotEnd, visualEnd) }
                }

                is MarkupStyle.H1 -> addStyle(cfg.headings.h1, visualStart, visualEnd)
                is MarkupStyle.H2 -> addStyle(cfg.headings.h2, visualStart, visualEnd)
                is MarkupStyle.H3 -> addStyle(cfg.headings.h3, visualStart, visualEnd)
                is MarkupStyle.H4 -> addStyle(cfg.headings.h4, visualStart, visualEnd)
                is MarkupStyle.H5 -> addStyle(cfg.headings.h5, visualStart, visualEnd)
                is MarkupStyle.H6 -> addStyle(cfg.headings.h6, visualStart, visualEnd)

                is MarkupStyle.Passthrough -> when (classifyPassthrough(style.rawMarkdown)) {
                    PassthroughKind.CodeFence -> styleCodeFence(span, style.rawMarkdown, visualStart, visualEnd)
                    PassthroughKind.HorizontalRule -> if (singleLine) {
                        addStyle(cfg.code.blockStyle, visualStart, visualEnd)
                    } else {
                        val revealed = selMax >= span.start && selMin <= span.end
                        addStyle(SpanStyle(color = if (revealed) cfg.divider.revealedTextColor else Color.Transparent), visualStart, visualEnd)
                        if (!revealed) {
                            dividerPainters += ThematicBreakSpanPainter(TextRange(visualStart, visualEnd), cfg.divider)
                        }
                    }
                    else -> addStyle(cfg.code.blockStyle, visualStart, visualEnd)
                }
            }
        }

        if (activeHighlightKeys != null && highlightCache.size > activeHighlightKeys.size) {
            highlightCache.keys.retainAll(activeHighlightKeys)
        }

        val quotePainters = buildMergedQuotePainters(quoteIntervals, cfg)
        painterHolder.painters = ArrayList<HyphenSpanPainter>(
            codeCardPainters.size + quotePainters.size + pillPainters.size + dividerPainters.size
        ).apply {
            addAll(codeCardPainters)
            addAll(quotePainters)
            addAll(pillPainters)
            addAll(dividerPainters)
        }
    }

    private fun TextFieldBuffer.applyVisualEdits(visualEdits: List<VisualEdit>) {
        val hasHeadingAnchor = visualEdits.any { it.isHeadingAnchor }
        if (hasHeadingAnchor) replace(0, 0, "\u200B")
        val adjustment = if (hasHeadingAnchor) 1 else 0
        for (i in visualEdits.lastIndex downTo 0) {
            val edit = visualEdits[i]
            if (edit.isHeadingAnchor) continue
            val safeStart = (edit.start + adjustment).coerceIn(0, length)
            val safeEnd = (edit.end + adjustment).coerceIn(safeStart, length)
            if (safeStart < length && safeEnd <= length && (safeStart < safeEnd || edit.start == edit.end)) {
                replace(safeStart, safeEnd, edit.replacement)
            }
        }
    }

    private fun TextFieldBuffer.applySyntaxHighlights(
        spanStart: Int,
        rawMarkdown: String,
        info: CodeFenceInfo,
        textLen: Int,
        visualIndex: VisualTransform.VisualOffsetIndex,
        highlighter: CodeHighlighter,
        activeHighlightKeys: MutableSet<HighlightCacheKey>?,
    ) {
        val bodyRange = CodeFenceUtils.extractBodyRange(rawMarkdown, info)
        if (bodyRange.isEmpty()) return
        val body = rawMarkdown.substring(bodyRange.first, bodyRange.last + 1)
        val key = HighlightCacheKey(info.language, body)
        activeHighlightKeys?.add(key)
        val highlights = highlightCache.getOrPut(key) { highlighter.highlight(body, info.language) }
        if (highlights.isEmpty()) return
        val bodyVisualStart = visualIndex.toVisual(spanStart + bodyRange.first).coerceIn(0, textLen)
        val bodyLen = body.length
        for (h in highlights) {
            val s = h.start.coerceIn(0, bodyLen)
            val e = h.end.coerceIn(s, bodyLen)
            if (s < e) {
                val vs = (bodyVisualStart + s).coerceIn(0, textLen)
                val ve = (bodyVisualStart + e).coerceIn(vs, textLen)
                if (vs < ve) addStyle(h.style, vs, ve)
            }
        }
    }

    private fun needsSelectionForReveal(
        spans: List<MarkupStyleRange>,
        cfg: HyphenStyleConfig,
        singleLine: Boolean,
    ): Boolean = !singleLine && spans.any { span ->
        span.style is MarkupStyle.Passthrough &&
            when (classifyPassthrough(span.style.rawMarkdown)) {
                PassthroughKind.HorizontalRule -> true
                PassthroughKind.CodeFence -> cfg.code.showLanguagePicker
                else -> false
            }
    }

    private fun buildMergedQuotePainters(
        intervals: List<Pair<Int, Int>>,
        cfg: HyphenStyleConfig,
    ): List<HyphenSpanPainter> {
        if (intervals.isEmpty()) return emptyList()
        val sorted = intervals.sortedBy { it.first }
        val result = ArrayList<HyphenSpanPainter>(sorted.size)
        fun flush(s: Int, e: Int) {
            result += BlockQuoteSpanPainter(
                range = TextRange(s, e),
                barColor = cfg.blockquote.barColor,
                barWidth = cfg.blockquote.barWidth,
                barCornerRadius = cfg.blockquote.barCornerRadius,
                backgroundColor = cfg.blockquote.backgroundColor,
                backgroundCornerRadius = cfg.blockquote.cornerRadius,
            )
        }
        var curStart = sorted[0].first
        var curEnd = sorted[0].second
        for (i in 1 until sorted.size) {
            val (s, e) = sorted[i]
            if (s <= curEnd + 1) curEnd = maxOf(curEnd, e) else {
                flush(curStart, curEnd)
                curStart = s
                curEnd = e
            }
        }
        flush(curStart, curEnd)
        return result
    }

    private fun SpanStyle.withoutBackground(): SpanStyle =
        if (background == Color.Unspecified || background == Color.Transparent) this
        else copy(background = Color.Unspecified)
}
