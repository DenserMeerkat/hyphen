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

internal data class RevealState(
    val fenceReveals: Map<Pair<Int, Int>, Pair<Boolean, Boolean>>,
    val revealedHorizontalRules: Set<Pair<Int, Int>>,
) {
    companion object {
        val Empty = RevealState(emptyMap(), emptySet())
    }
}

/**
 * Single-pass reveal computation with lazy [HyphenTextState.selection] read so docs without
 * revealable code fences or horizontal rules never subscribe to cursor changes.
 */
internal fun computeRevealState(
    state: HyphenTextState,
    showLanguagePicker: Boolean,
    isSingleLine: Boolean,
    includeHorizontalRules: Boolean,
): RevealState {
    if (isSingleLine || (!showLanguagePicker && !includeHorizontalRules)) return RevealState.Empty
    val spans = state.spans
    var selLoaded = false
    var selMin = -1
    var selMax = -1
    fun ensureSelection() {
        if (!selLoaded) {
            val sel = state.selection
            selMin = minOf(sel.start, sel.end)
            selMax = maxOf(sel.start, sel.end)
            selLoaded = true
        }
    }
    var fences: HashMap<Pair<Int, Int>, Pair<Boolean, Boolean>>? = null
    var hrs: HashSet<Pair<Int, Int>>? = null
    for (i in spans.indices) {
        val span = spans[i]
        val pt = span.style as? MarkupStyle.Passthrough ?: continue
        when (classifyPassthrough(pt.rawMarkdown)) {
            PassthroughKind.CodeFence -> {
                if (!showLanguagePicker) continue
                val info = CodeFenceUtils.parseOpening(pt.rawMarkdown) ?: continue
                if (!CodeFenceUtils.shouldHideFence(info, true, isSingleLine = false)) continue
                ensureSelection()
                val openRev = CodeFenceUtils.isOpeningLineTouched(span.start, info, selMin, selMax)
                val closeRev = CodeFenceUtils.isClosingLineTouched(span.start, span.end, info, selMin, selMax)
                if (openRev || closeRev) {
                    val map = fences ?: HashMap<Pair<Int, Int>, Pair<Boolean, Boolean>>().also { fences = it }
                    map[span.start to span.end] = openRev to closeRev
                }
            }
            PassthroughKind.HorizontalRule -> {
                if (!includeHorizontalRules) continue
                ensureSelection()
                if (selMax >= span.start && selMin <= span.end) {
                    val set = hrs ?: HashSet<Pair<Int, Int>>().also { hrs = it }
                    set.add(span.start to span.end)
                }
            }
            else -> {}
        }
    }
    return if (fences == null && hrs == null) RevealState.Empty
    else RevealState(fences ?: emptyMap(), hrs ?: emptySet())
}

/**
 * Computes which closed code fences currently have their opening or closing line touched by the selection.
 * Called inside `derivedStateOf` outside `SubcomposeLayout` so normal cursor movement inside prose
 * or code bodies does not re-measure overlay slots.
 */
internal fun computeFenceRevealMap(
    state: HyphenTextState,
    showLanguagePicker: Boolean,
    isSingleLine: Boolean,
): Map<Pair<Int, Int>, Pair<Boolean, Boolean>> = computeRevealState(
    state = state,
    showLanguagePicker = showLanguagePicker,
    isSingleLine = isSingleLine,
    includeHorizontalRules = false,
).fenceReveals

private val DefaultCodeHeaderEnd: @Composable (CodeBlockScope) -> Unit = {
    CodeLanguagePicker(it, Modifier.padding(top = 4.dp, end = 4.dp))
}

private val DefaultCodeFooterEnd: @Composable (CodeBlockScope) -> Unit = {
    CodeCopyButton(it, Modifier.padding(bottom = 4.dp, end = 4.dp))
}

/**
 * Subcomposes and places guarded header/footer slots for visible code fences.
 * Each slot is constrained to `maxHeight = lineHeightPx` with `clipToBounds()`, and only the tight
 * start/end boxes are placed so clicks in the empty middle gap pass straight through to `BasicTextField`.
 * Returned [PlacedCodeSlot] coordinates are in un-scrolled text-space; subtract scroll at placement time.
 */
internal fun SubcomposeMeasureScope.subcomposeCodeBlockChrome(
    state: HyphenTextState,
    layoutResult: TextLayoutResult,
    visualIndex: VisualTransform.VisualOffsetIndex,
    codeStyle: CodeStyles,
    interactions: CodeBlockInteractions,
    fenceRevealByKey: Map<Pair<Int, Int>, Pair<Boolean, Boolean>>,
    scrollY: Int,
    viewportHeight: Int,
    cullVertically: Boolean,
    enabled: Boolean,
    readOnly: Boolean,
    isLineVisible: (lineTop: Float, lineBottom: Float) -> Boolean,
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
    var placed: MutableList<PlacedCodeSlot>? = null

    fun measureSlot(
        key: String,
        lineTop: Float,
        lineBottom: Float,
        maxWidth: Int,
        maxHeight: Int,
        scope: CodeBlockScope,
        content: (@Composable (CodeBlockScope) -> Unit)?,
    ): Placeable? {
        if (content == null || maxWidth <= 0) return null
        val measurables = subcompose(key) {
            val visible by remember(lineTop, lineBottom) {
                derivedStateOf { isLineVisible(lineTop, lineBottom) }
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
        val lineTopFloat = layoutResult.getLineTop(line)
        val lineBottomFloat = layoutResult.getLineBottom(line)
        val lineTop = lineTopFloat.roundToInt()
        val lineBottom = lineBottomFloat.roundToInt()
        val lineHeightPx = (lineBottom - lineTop).coerceAtLeast(0)
        if (lineHeightPx <= 0) return

        val paddedTop = lineTopFloat - cardVPadPx
        val paddedBottom = lineBottomFloat + cardVPadPx
        if (cullVertically && (paddedBottom < scrollY || paddedTop > scrollY + viewportHeight)) {
            return
        }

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
            measureSlot("${keyPrefix}_s", paddedTop, paddedBottom, layoutWidth, lineHeightPx, buildScope(lineHeightPx), startContent)
        } else null
        val reservedPx = if (lineRevealed) {
            (layoutResult.getLineRight(line) - layoutResult.getLineLeft(line)).roundToInt().coerceAtLeast(0)
        } else {
            startPlaceable?.width ?: 0
        }
        val endPlaceable = measureSlot(
            "${keyPrefix}_e",
            paddedTop,
            paddedBottom,
            endSlotMaxWidth(layoutWidth + cardHPadPx, reservedPx, gapPx),
            endMaxHeightPx,
            buildScope(endMaxHeightPx),
            endContent,
        )

        if (startPlaceable != null) {
            val sx = if (isRtl) (layoutWidth - startPlaceable.width).coerceAtLeast(0) else 0
            val list = placed ?: ArrayList<PlacedCodeSlot>().also { placed = it }
            list.add(PlacedCodeSlot(startPlaceable, sx, lineTop + (lineHeightPx - startPlaceable.height) / 2))
        }
        if (endPlaceable != null) {
            val ex = if (isRtl) -cardHPadPx else layoutWidth + cardHPadPx - endPlaceable.width
            val ey = if (isHeader) {
                lineTop - cardVPadPx
            } else {
                lineBottom + cardVPadPx - endPlaceable.height
            }
            val list = placed ?: ArrayList<PlacedCodeSlot>().also { placed = it }
            list.add(PlacedCodeSlot(endPlaceable, ex, ey))
        }
    }

    val headerEnd = interactions.headerEnd ?: if (codeStyle.showLanguagePicker) DefaultCodeHeaderEnd else null
    val baseFooterEnd = interactions.footerEnd ?: if (codeStyle.showCopyButton) DefaultCodeFooterEnd else null
    var fenceOrdinal = 0
    for (span in state.spans) {
        val passthrough = span.style as? MarkupStyle.Passthrough ?: continue
        if (classifyPassthrough(passthrough.rawMarkdown) != PassthroughKind.CodeFence) continue
        val ordinal = fenceOrdinal++
        val info = CodeFenceUtils.parseOpening(passthrough.rawMarkdown) ?: continue
        val body = CodeFenceUtils.extractBody(passthrough.rawMarkdown, info)
        val hideMarkers = CodeFenceUtils.shouldHideFence(info, codeStyle.showLanguagePicker, isSingleLine = false)
        val reveal = fenceRevealByKey[span.start to span.end]
        val openRevealed = !hideMarkers || (reveal?.first == true)
        val closeRevealed = !hideMarkers || (reveal?.second == true)

        placeLine(
            "cb_h_$ordinal", span, span.start, info, passthrough.rawMarkdown, body,
            openRevealed, closeRevealed, openRevealed, true, interactions.headerStart, headerEnd,
        )

        val closeRel = info.closingLineStart ?: continue
        val footerEnd = if (interactions.footerEnd != null || body.isNotEmpty()) baseFooterEnd else null
        placeLine(
            "cb_f_$ordinal", span, span.start + closeRel, info, passthrough.rawMarkdown, body,
            openRevealed, closeRevealed, closeRevealed, false, interactions.footerStart, footerEnd,
        )
    }

    return placed ?: emptyList()
}
