package com.denser.hyphen.ui.internal

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.denser.hyphen.ui.style.DividerLineStyle
import com.denser.hyphen.ui.style.DividerStyle

/** Extra draw padding outside the inner text layout box, used to expand `clipRect` safely. */
internal class DrawSlop(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    companion object {
        val Zero = DrawSlop(0f, 0f, 0f, 0f)
    }
}

/**
 * Draws background/chrome shapes behind text inside [drawSpanPainters].
 * Coordinates are translated to the inner text origin (`contentPaddingPx` from the outer edge).
 */
internal interface HyphenSpanPainter {
    val range: TextRange
    fun DrawScope.draw(layoutResult: TextLayoutResult, sharedPath: Path, contentPaddingPx: Float = 0f)
    fun DrawScope.draw(
        layoutResult: TextLayoutResult,
        sharedPath: Path,
        contentPaddingPx: Float,
        fontSizeSpans: List<AnnotatedString.Range<SpanStyle>>,
    ) = draw(layoutResult, sharedPath, contentPaddingPx)
    fun DrawScope.drawSlop(contentPaddingPx: Float = 0f): DrawSlop = DrawSlop.Zero
}

internal class SpanPainterHolder {
    var painters: List<HyphenSpanPainter> = emptyList()
    val sharedPath: Path = Path()
    var visualIndex: VisualTransform.VisualOffsetIndex? = null
    var visualIndexSpansVersion: Int = -1
    var visualIndexRawTextLen: Int = -1
    private var cachedFontSizeText: AnnotatedString? = null
    private var cachedFontSizeSpans: List<AnnotatedString.Range<SpanStyle>> = emptyList()

    fun fontSizeSpansFor(text: AnnotatedString): List<AnnotatedString.Range<SpanStyle>> {
        if (cachedFontSizeText !== text) {
            cachedFontSizeText = text
            var filtered: ArrayList<AnnotatedString.Range<SpanStyle>>? = null
            val all = text.spanStyles
            for (i in all.indices) {
                val r = all[i]
                val fs = r.item.fontSize
                if (fs.isSp || fs.isEm) {
                    if (filtered == null) filtered = ArrayList()
                    filtered.add(r)
                }
            }
            cachedFontSizeSpans = filtered ?: emptyList()
        }
        return cachedFontSizeSpans
    }
}

internal class RoundedCornerSpanPainter(
    override val range: TextRange,
    private val backgroundColor: Color,
    private val cornerRadius: TextUnit,
    private val horizontalPadding: TextUnit = 0.sp,
    private val verticalPadding: TextUnit = 0.sp,
    private val fullParagraph: Boolean = false,
) : HyphenSpanPainter {

    override fun DrawScope.draw(layoutResult: TextLayoutResult, sharedPath: Path, contentPaddingPx: Float) {
        draw(layoutResult, sharedPath, contentPaddingPx, layoutResult.layoutInput.text.spanStyles)
    }

    override fun DrawScope.draw(
        layoutResult: TextLayoutResult,
        sharedPath: Path,
        contentPaddingPx: Float,
        fontSizeSpans: List<AnnotatedString.Range<SpanStyle>>,
    ) {
        val textLen = layoutResult.layoutInput.text.length
        if (textLen == 0) return
        val start = range.start.coerceIn(0, textLen - 1)
        val end = range.end.coerceIn(start, textLen)
        if (start >= end) return

        val radius = CornerRadius(cornerRadius.toPx())
        val hPad = horizontalPadding.toPx()
        val vPad = verticalPadding.toPx()

        if (fullParagraph) {
            val startLine = layoutResult.getLineForOffset(start)
            val endLine = layoutResult.getLineForOffset((end - 1).coerceAtLeast(start))
            val top = layoutResult.getLineTop(startLine) - vPad
            val bottom = layoutResult.getLineBottom(endLine) + vPad
            sharedPath.rewind()
            sharedPath.addRoundRect(
                RoundRect(
                    rect = Rect(-hPad, top, layoutResult.size.width.toFloat() + hPad, bottom),
                    cornerRadius = radius,
                )
            )
            drawPath(sharedPath, backgroundColor, style = Fill)
            return
        }

        val boxes = computeSpanLineBoxes(layoutResult, start, end, fontSizeSpans)
        for (i in boxes.indices) {
            val box = boxes[i]
            sharedPath.rewind()
            sharedPath.addRoundRect(
                RoundRect(
                    rect = Rect(
                        left = box.left - hPad,
                        top = box.top - vPad,
                        right = box.right + hPad,
                        bottom = box.bottom + vPad,
                    ),
                    topLeft = if (i == 0) radius else CornerRadius.Zero,
                    bottomLeft = if (i == 0) radius else CornerRadius.Zero,
                    topRight = if (i == boxes.lastIndex) radius else CornerRadius.Zero,
                    bottomRight = if (i == boxes.lastIndex) radius else CornerRadius.Zero,
                )
            )
            drawPath(sharedPath, backgroundColor, style = Fill)
        }
    }

    override fun DrawScope.drawSlop(contentPaddingPx: Float): DrawSlop {
        val h = horizontalPadding.toPx()
        val v = verticalPadding.toPx()
        return DrawSlop(left = h, top = v, right = h, bottom = v)
    }
}

/**
 * Draws a blockquote indicator bar in the start `horizontalPadding` gutter (mirrored in RTL)
 * and an optional background extending symmetrically into both horizontal gutters.
 */
internal class BlockQuoteSpanPainter(
    override val range: TextRange,
    private val barColor: Color,
    private val barWidth: Dp,
    private val barCornerRadius: Dp,
    private val backgroundColor: Color,
    private val backgroundCornerRadius: Dp,
) : HyphenSpanPainter {

    override fun DrawScope.draw(layoutResult: TextLayoutResult, sharedPath: Path, contentPaddingPx: Float) {
        val textLen = layoutResult.layoutInput.text.length
        if (textLen == 0) return
        val start = range.start.coerceIn(0, textLen - 1)
        val end = range.end.coerceIn(start, textLen)
        val startLine = layoutResult.getLineForOffset(start)
        val endLine = layoutResult.getLineForOffset((end - 1).coerceAtLeast(start))

        val top = layoutResult.getLineTop(startLine)
        val bottom = layoutResult.getLineBottom(endLine)
        val height = (bottom - top).coerceAtLeast(0f)
        val width = layoutResult.size.width.toFloat()
        val isRtl = layoutResult.getParagraphDirection(start) == ResolvedTextDirection.Rtl

        if (backgroundColor != Color.Transparent) {
            val bgRadius = backgroundCornerRadius.toPx()
            drawRoundRect(
                color = backgroundColor,
                topLeft = Offset(-contentPaddingPx, top),
                size = Size(width + contentPaddingPx * 2f, height),
                cornerRadius = CornerRadius(bgRadius, bgRadius),
            )
        }

        val bw = barWidth.toPx()
        val br = barCornerRadius.toPx()
        val barX = if (isRtl) (width + contentPaddingPx - bw).coerceAtLeast(0f) else -contentPaddingPx
        drawRoundRect(
            color = barColor,
            topLeft = Offset(barX, top),
            size = Size(bw, height),
            cornerRadius = CornerRadius(br, br),
        )
    }

    override fun DrawScope.drawSlop(contentPaddingPx: Float): DrawSlop =
        DrawSlop(left = contentPaddingPx, top = 0f, right = contentPaddingPx, bottom = 0f)
}

internal class ThematicBreakSpanPainter(
    override val range: TextRange,
    private val style: DividerStyle,
) : HyphenSpanPainter {

    override fun DrawScope.draw(layoutResult: TextLayoutResult, sharedPath: Path, contentPaddingPx: Float) {
        val textLen = layoutResult.layoutInput.text.length
        if (textLen == 0) return
        val start = range.start.coerceIn(0, textLen - 1)
        val line = layoutResult.getLineForOffset(start)
        val centerY = (layoutResult.getLineTop(line) + layoutResult.getLineBottom(line)) / 2f
        val strokeWidth = style.thickness.toPx()
        if (strokeWidth <= 0f) return
        val inset = style.horizontalInset.toPx().coerceAtLeast(0f)
        val capRadius = strokeWidth / 2f
        val startX = inset + capRadius
        val endX = layoutResult.size.width.toFloat() - inset - capRadius
        if (endX <= startX) return

        val effect = style.pathEffect ?: when (style.lineStyle) {
            DividerLineStyle.Solid -> null
            DividerLineStyle.Dashed -> PathEffect.dashPathEffect(floatArrayOf(strokeWidth * 4f, strokeWidth * 3f))
            DividerLineStyle.Dotted -> PathEffect.dashPathEffect(floatArrayOf(0.01f, strokeWidth * 3f))
        }

        drawLine(
            color = style.color,
            start = Offset(startX, centerY),
            end = Offset(endX, centerY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
            pathEffect = effect,
        )
    }
}

/** Viewport-culled `drawBehind` pass for all [HyphenSpanPainter]s emitted by the output transformation. */
internal fun Modifier.drawSpanPainters(
    holder: SpanPainterHolder,
    textLayoutResult: () -> TextLayoutResult?,
    scrollState: ScrollState,
    horizontalPadding: Dp = 8.dp,
    isSingleLine: Boolean = false,
): Modifier = this.drawBehind {
    val layout = textLayoutResult() ?: return@drawBehind
    val painters = holder.painters
    if (painters.isEmpty()) return@drawBehind
    val textLen = layout.layoutInput.text.length
    if (textLen == 0) return@drawBehind

    val scrollX = if (isSingleLine) scrollState.value else 0
    val scrollY = if (isSingleLine) 0 else scrollState.value
    val visibleTop = scrollY.toFloat()
    val visibleBottom = visibleTop + size.height
    val contentLeft = horizontalPadding.toPx()
    val contentRight = (size.width - contentLeft).coerceAtLeast(contentLeft)
    val fontSizeSpans = holder.fontSizeSpansFor(layout.layoutInput.text)

    for (i in painters.indices) {
        val painter = painters[i]
        val start = painter.range.start.coerceIn(0, textLen - 1)
        val end = painter.range.end.coerceIn(start, textLen)
        val startLine = layout.getLineForOffset(start)
        val endLine = layout.getLineForOffset((end - 1).coerceAtLeast(start))
        if (layout.getLineBottom(endLine) < visibleTop || layout.getLineTop(startLine) > visibleBottom) {
            continue
        }

        val slop = with(painter) { drawSlop(contentLeft) }
        clipRect(
            left = (contentLeft - slop.left).coerceAtLeast(0f),
            top = -slop.top,
            right = (contentRight + slop.right).coerceAtMost(size.width),
            bottom = size.height + slop.bottom,
        ) {
            translate(left = contentLeft - scrollX, top = -scrollY.toFloat()) {
                with(painter) { draw(layout, holder.sharedPath, contentLeft, fontSizeSpans) }
            }
        }
    }
}

private fun DrawScope.computeSpanLineBoxes(
    layoutResult: TextLayoutResult,
    start: Int,
    end: Int,
    fontSizeSpans: List<AnnotatedString.Range<SpanStyle>>,
): List<Rect> {
    val firstLine = layoutResult.getLineForOffset(start)
    val lastLine = layoutResult.getLineForOffset((end - 1).coerceAtLeast(start))
    val result = ArrayList<Rect>(lastLine - firstLine + 1)
    val layoutText = layoutResult.layoutInput.text.text

    for (line in firstLine..lastLine) {
        val rawLineStart = layoutResult.getLineStart(line)
        val rawLineEndExcl = layoutResult.getLineEnd(line, visibleEnd = true)
        val lineStart = maxOf(start, rawLineStart)
        val lineEndExcl = minOf(end, rawLineEndExcl)
        if (lineStart >= lineEndExcl) continue

        val lineTop = layoutResult.getLineTop(line)
        val lineBottom = layoutResult.getLineBottom(line)
        val baseline = layoutResult.getLineBaseline(line)
        val fontSizePx = resolveSpanFontSizePx(layoutResult, fontSizeSpans, lineStart, lineEndExcl)
        val top = if (fontSizePx != null) maxOf(lineTop, baseline - fontSizePx * 0.88f) else lineTop
        val bottom = if (fontSizePx != null) minOf(lineBottom, baseline + fontSizePx * 0.24f) else lineBottom

        val lastChar = (lineEndExcl - 1).coerceAtLeast(lineStart)
        if (lineStart == rawLineStart && lineEndExcl == rawLineEndExcl) {
            val minX = layoutResult.getLineLeft(line)
            val maxX = layoutResult.getLineRight(line)
            if (maxX > minX) result += Rect(minX, top, maxX, bottom)
            continue
        }

        if (lastChar - lineStart > 1 &&
            layoutResult.getParagraphDirection(lineStart) == ResolvedTextDirection.Ltr &&
            !containsPotentialBidiChar(layoutText, lineStart, lineEndExcl)
        ) {
            val startBox = layoutResult.getBoundingBox(lineStart)
            val endBox = layoutResult.getBoundingBox(lastChar)
            val minX = minOf(startBox.left, endBox.left)
            val maxX = maxOf(startBox.right, endBox.right)
            if (maxX > minX) result += Rect(minX, top, maxX, bottom)
            continue
        }

        val startBox = layoutResult.getBoundingBox(lineStart)
        val endBox = layoutResult.getBoundingBox(lastChar)
        val left = minOf(startBox.left, endBox.left)
        val right = maxOf(startBox.right, endBox.right)

        if (lastChar - lineStart > 1 && layoutResult.getLineForOffset(lineStart) == layoutResult.getLineForOffset(lastChar)) {
            var minX = left
            var maxX = right
            if (lastChar - lineStart <= 256) {
                for (c in lineStart..lastChar) {
                    val b = layoutResult.getBoundingBox(c)
                    if (b.left < minX) minX = b.left
                    if (b.right > maxX) maxX = b.right
                }
            }
            if (maxX > minX) result += Rect(minX, top, maxX, bottom)
        } else if (right > left) {
            result += Rect(left, top, right, bottom)
        }
    }
    return result
}

private fun containsPotentialBidiChar(text: String, start: Int, end: Int): Boolean {
    for (i in start until end) {
        val code = text[i].code
        if (code < 0x0590) continue
        if (code in 0x0590..0x08FF ||
            code in 0xFB1D..0xFEFC ||
            code in 0x202A..0x202E ||
            code in 0x2066..0x2069 ||
            code == 0x061C ||
            code == 0x200F ||
            code in 0xD800..0xDFFF
        ) {
            return true
        }
    }
    return false
}

private fun DrawScope.resolveSpanFontSizePx(
    layoutResult: TextLayoutResult,
    fontSizeSpans: List<AnnotatedString.Range<SpanStyle>>,
    start: Int,
    end: Int,
): Float? {
    val baseSize = layoutResult.layoutInput.style.fontSize
    val basePx = if (baseSize.isSp) baseSize.toPx() else null
    if (fontSizeSpans.isEmpty()) return basePx
    var maxSpanPx: Float? = null
    for (i in fontSizeSpans.indices) {
        val range = fontSizeSpans[i]
        if (range.end <= start || range.start >= end) continue
        val fs = range.item.fontSize
        val px = when {
            fs.isSp -> fs.toPx()
            fs.isEm && basePx != null -> basePx * fs.value
            else -> null
        }
        if (px != null && (maxSpanPx == null || px > maxSpanPx)) {
            maxSpanPx = px
        }
    }
    return maxSpanPx ?: basePx
}
