package com.denser.hyphen.ui.internal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeMeasureScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.denser.hyphen.markdown.CodeFenceInfo
import com.denser.hyphen.markdown.CodeFenceUtils
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.state.HyphenTextState
import com.denser.hyphen.ui.code.CodeCopyButton
import com.denser.hyphen.ui.code.CodeLanguagePicker
import com.denser.hyphen.ui.code.LocalCodeSlotVisible
import com.denser.hyphen.ui.interaction.CodeBlockInteractions
import com.denser.hyphen.ui.interaction.CodeBlockScope
import com.denser.hyphen.ui.interaction.PassthroughKind
import com.denser.hyphen.ui.interaction.classifyPassthrough
import com.denser.hyphen.ui.style.CodeStyles
import kotlin.math.roundToInt

internal val CodeCardHorizontalPadding = 6.sp
internal val CodeCardVerticalPadding = 2.sp

/**
 * Computes the safe max width for an end-aligned chrome slot so it never overlaps a visible
 * start slot or revealed fence text (plus [gapPx] spacing when [reservedWidthPx] is non-zero).
 */
internal fun endSlotMaxWidth(layoutWidth: Int, reservedWidthPx: Int, gapPx: Int): Int {
    if (layoutWidth <= 0) return 0
    val reserved = if (reservedWidthPx > 0) reservedWidthPx + gapPx else 0
    return (layoutWidth - reserved).coerceAtLeast(0)
}

internal class PlacedCodeSlot(
    val placeable: Placeable,
    val x: Int,
    val y: Int,
)

/**
 * Computes which closed code fences currently have their opening or closing line touched by the selection.
 * Called inside `derivedStateOf` outside `SubcomposeLayout` so normal cursor movement inside prose
 * or code bodies does not re-measure overlay slots.
 */
internal fun computeFenceRevealMap(
    state: HyphenTextState,
    showLanguagePicker: Boolean,
    isSingleLine: Boolean,
): Map<Pair<Int, Int>, Pair<Boolean, Boolean>> {
    if (isSingleLine || !showLanguagePicker) return emptyMap()
    val sel = state.selection
    val selMin = minOf(sel.start, sel.end)
    val selMax = maxOf(sel.start, sel.end)
    val result = HashMap<Pair<Int, Int>, Pair<Boolean, Boolean>>()
    for (span in state.spans) {
        val pt = span.style as? MarkupStyle.Passthrough ?: continue
        if (classifyPassthrough(pt.rawMarkdown) != PassthroughKind.CodeFence) continue
        val info = CodeFenceUtils.parseOpening(pt.rawMarkdown) ?: continue
        if (!CodeFenceUtils.shouldHideFence(info, showLanguagePicker, isSingleLine = false)) continue
        val openRev = CodeFenceUtils.isOpeningLineTouched(span.start, info, selMin, selMax)
        val closeRev = CodeFenceUtils.isClosingLineTouched(span.start, span.end, info, selMin, selMax)
        if (openRev || closeRev) result[span.start to span.end] = openRev to closeRev
    }
    return result
}

/**
 * Subcomposes and places guarded header/footer slots for visible code fences.
 * Each slot is constrained to `maxHeight = lineHeightPx` with `clipToBounds()`, and only the tight
 * start/end boxes are placed so clicks in the empty middle gap pass straight through to `BasicTextField`.
 */
internal fun SubcomposeMeasureScope.subcomposeCodeBlockChrome(
    state: HyphenTextState,
    layoutResult: TextLayoutResult,
    visualIndex: VisualTransform.VisualOffsetIndex,
    codeStyle: CodeStyles,
    interactions: CodeBlockInteractions,
    fenceRevealByKey: Map<Pair<Int, Int>, Pair<Boolean, Boolean>>,
    scrollX: Int,
    scrollY: Int,
    enabled: Boolean,
    readOnly: Boolean,
    isVisible: (MarkupStyleRange, Int) -> Boolean,
    onCopyText: (String, String) -> Unit,
): List<PlacedCodeSlot> {
    val textLen = layoutResult.layoutInput.text.length
    val layoutWidth = layoutResult.size.width
    if (textLen == 0 || layoutWidth <= 0) return emptyList()

    val hasAnySlot = codeStyle.showLanguagePicker || codeStyle.showCopyButton ||
        interactions.headerStart != null || interactions.headerEnd != null ||
        interactions.footerStart != null || interactions.footerEnd != null
    if (!hasAnySlot) return emptyList()

    val gapPx = 4.dp.roundToPx()
    val hasCard = codeStyle.blockBackground != Color.Transparent
    val cardHPadPx = if (hasCard) CodeCardHorizontalPadding.roundToPx() else 0
    val cardVPadPx = if (hasCard) CodeCardVerticalPadding.roundToPx() else 0
    val placed = mutableListOf<PlacedCodeSlot>()

    fun measureSlot(
        key: String,
        span: MarkupStyleRange,
        anchorOffset: Int,
        maxWidth: Int,
        maxHeight: Int,
        scope: CodeBlockScope,
        content: (@Composable (CodeBlockScope) -> Unit)?,
    ): Placeable? {
        if (content == null || maxWidth <= 0) return null
        val measurables = subcompose(key) {
            val visible by remember(span, anchorOffset, state) {
                derivedStateOf { isVisible(span, anchorOffset) }
            }
            Box(Modifier.clipToBounds()) {
                CompositionLocalProvider(LocalCodeSlotVisible provides visible) {
                    content(scope)
                }
            }
        }
        return measurables.firstOrNull()?.measure(Constraints(0, maxWidth, 0, maxHeight))
    }

    fun placeLine(
        keyPrefix: String,
        span: MarkupStyleRange,
        anchorOffset: Int,
        info: CodeFenceInfo,
        rawMarkdown: String,
        body: String,
        openRevealed: Boolean,
        closeRevealed: Boolean,
        lineRevealed: Boolean,
        isHeader: Boolean,
        startContent: (@Composable (CodeBlockScope) -> Unit)?,
        endContent: (@Composable (CodeBlockScope) -> Unit)?,
    ) {
        if (startContent == null && endContent == null) return
        val visOffset = visualIndex.toVisual(anchorOffset).coerceIn(0, textLen - 1)
        val line = layoutResult.getLineForOffset(visOffset)
        val lineTop = layoutResult.getLineTop(line).roundToInt()
        val lineBottom = layoutResult.getLineBottom(line).roundToInt()
        val lineHeightPx = (lineBottom - lineTop).coerceAtLeast(0)
        if (lineHeightPx <= 0) return

        val endMaxHeightPx = lineHeightPx + cardVPadPx
        fun buildScope(maxHeightPx: Int) = CodeBlockScope(
            span = span,
            language = info.language,
            languages = codeStyle.languages,
            code = body,
            rawMarkdown = rawMarkdown,
            isClosed = info.closingLineStart != null,
            isOpeningLineRevealed = openRevealed,
            isClosingLineRevealed = closeRevealed,
            isReadOnly = readOnly,
            enabled = enabled,
            maxHeight = maxHeightPx.toDp(),
            textColor = codeStyle.fenceMarkerColor,
            chipStyle = codeStyle.chipStyle,
            state = state,
            onCopyText = onCopyText,
        )

        val isRtl = layoutResult.getParagraphDirection(visOffset) == ResolvedTextDirection.Rtl
        val startPlaceable = if (!lineRevealed) {
            measureSlot("${keyPrefix}_s", span, anchorOffset, layoutWidth, lineHeightPx, buildScope(lineHeightPx), startContent)
        } else null
        val reservedPx = if (lineRevealed) {
            (layoutResult.getLineRight(line) - layoutResult.getLineLeft(line)).roundToInt().coerceAtLeast(0)
        } else {
            startPlaceable?.width ?: 0
        }
        val endPlaceable = measureSlot(
            "${keyPrefix}_e",
            span,
            anchorOffset,
            endSlotMaxWidth(layoutWidth + cardHPadPx, reservedPx, gapPx),
            endMaxHeightPx,
            buildScope(endMaxHeightPx),
            endContent,
        )

        startPlaceable?.let {
            val sx = if (isRtl) (layoutWidth - it.width).coerceAtLeast(0) else 0
            placed += PlacedCodeSlot(it, sx - scrollX, lineTop + (lineHeightPx - it.height) / 2 - scrollY)
        }
        endPlaceable?.let {
            val ex = if (isRtl) -cardHPadPx else layoutWidth + cardHPadPx - it.width
            val ey = if (isHeader) {
                lineTop - cardVPadPx
            } else {
                lineBottom + cardVPadPx - it.height
            }
            placed += PlacedCodeSlot(it, ex - scrollX, ey - scrollY)
        }
    }

    for (span in state.spans) {
        val passthrough = span.style as? MarkupStyle.Passthrough ?: continue
        if (classifyPassthrough(passthrough.rawMarkdown) != PassthroughKind.CodeFence) continue
        val info = CodeFenceUtils.parseOpening(passthrough.rawMarkdown) ?: continue
        val body = CodeFenceUtils.extractBody(passthrough.rawMarkdown, info)
        val hideMarkers = CodeFenceUtils.shouldHideFence(info, codeStyle.showLanguagePicker, isSingleLine = false)
        val reveal = fenceRevealByKey[span.start to span.end] ?: (false to false)
        val openRevealed = !hideMarkers || reveal.first
        val closeRevealed = !hideMarkers || reveal.second

        val headerEnd = interactions.headerEnd ?: if (codeStyle.showLanguagePicker) {
            { CodeLanguagePicker(it, Modifier.padding(top = 4.dp, end = 4.dp)) }
        } else null
        placeLine(
            "cb_h_${span.start}_${span.end}", span, span.start, info, passthrough.rawMarkdown, body,
            openRevealed, closeRevealed, openRevealed, true, interactions.headerStart, headerEnd,
        )

        val closeRel = info.closingLineStart ?: continue
        val footerEnd = interactions.footerEnd ?: if (codeStyle.showCopyButton && body.isNotEmpty()) {
            { CodeCopyButton(it, Modifier.padding(bottom = 4.dp, end = 4.dp)) }
        } else null
        placeLine(
            "cb_f_${span.start}_${span.end}", span, span.start + closeRel, info, passthrough.rawMarkdown, body,
            openRevealed, closeRevealed, closeRevealed, false, interactions.footerStart, footerEnd,
        )
    }

    return placed
}
