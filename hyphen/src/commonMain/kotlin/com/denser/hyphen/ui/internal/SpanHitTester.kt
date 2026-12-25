package com.denser.hyphen.ui.internal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.text.TextLayoutResult
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.StyleSets
import com.denser.hyphen.state.HyphenTextState
import com.denser.hyphen.ui.interaction.SpanAnchor

internal data class SpanHitResult(
    val span: MarkupStyleRange,
    val overlappingSpans: List<MarkupStyleRange>,
    val hitOffset: Int,
    val visualStart: Int,
    val visualEnd: Int,
    val anchor: SpanAnchor,
)

internal object SpanHitTester {

    fun findSpanAt(
        localPos: Offset,
        layoutResult: TextLayoutResult,
        scrollX: Int,
        scrollY: Int,
        state: HyphenTextState,
        candidates: List<MarkupStyleRange>,
        hostCoordinates: LayoutCoordinates? = null,
        viewportWidth: Int = 0,
        viewportHeight: Int = 0,
    ): SpanHitResult? {
        if (candidates.isEmpty()) return null
        val textLen = layoutResult.layoutInput.text.length
        if (textLen == 0) return null

        val textPos = Offset(localPos.x + scrollX, localPos.y + scrollY)
        if (textPos.y < 0f || textPos.y > layoutResult.size.height) return null

        val line = layoutResult.getLineForVerticalPosition(textPos.y)
        if (textPos.y < layoutResult.getLineTop(line) || textPos.y > layoutResult.getLineBottom(line)) {
            return null
        }
        if (textPos.x < layoutResult.getLineLeft(line) - 1f || textPos.x > layoutResult.getLineRight(line) + 1f) {
            return null
        }

        val rawOffset = layoutResult.getOffsetForPosition(textPos)
        val hitChar = resolveHitCharOffset(rawOffset, textPos, layoutResult, textLen) ?: return null

        val edits = VisualTransform.buildEdits(state.textFieldState.text, state.spans)
        data class HitCandidate(val span: MarkupStyleRange, val visStart: Int, val visEnd: Int)

        val matches = mutableListOf<HitCandidate>()
        for (span in candidates) {
            val visStart = VisualTransform.toVisual(span.start, edits).coerceIn(0, textLen - 1)
            val visEnd = VisualTransform.toVisual(span.end, edits).coerceIn(visStart, textLen)
            if (hitChar in visStart until visEnd) {
                matches += HitCandidate(span, visStart, visEnd)
            }
        }
        if (matches.isEmpty()) return null

        matches.sortWith(
            compareBy<HitCandidate> { spanHitPriority(it.span.style) }
                .thenBy { it.span.end - it.span.start }
        )

        val best = matches.first()
        val rawHitOffset = resolveRawOffset(
            span = best.span,
            hitChar = hitChar,
            visStart = best.visStart,
            visEnd = best.visEnd,
            edits = edits,
        )
        val anchor = computeAnchorForSpan(
            span = best.span,
            hitOffset = rawHitOffset,
            layoutResult = layoutResult,
            scrollX = scrollX,
            scrollY = scrollY,
            state = state,
            hostCoordinates = hostCoordinates,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            tapOffset = localPos,
            edits = edits,
        ) ?: return null

        return SpanHitResult(
            span = best.span,
            overlappingSpans = matches.map { it.span },
            hitOffset = rawHitOffset,
            visualStart = best.visStart,
            visualEnd = best.visEnd,
            anchor = anchor,
        )
    }

    fun computeAnchorForSpan(
        span: MarkupStyleRange,
        hitOffset: Int,
        layoutResult: TextLayoutResult,
        scrollX: Int,
        scrollY: Int,
        state: HyphenTextState,
        hostCoordinates: LayoutCoordinates? = null,
        viewportWidth: Int = 0,
        viewportHeight: Int = 0,
        tapOffset: Offset? = null,
        edits: List<VisualEdit> = VisualTransform.buildEdits(state.textFieldState.text, state.spans),
    ): SpanAnchor? {
        val textLen = layoutResult.layoutInput.text.length
        if (textLen == 0) return null

        val visStart = VisualTransform.toVisual(span.start, edits).coerceIn(0, textLen - 1)
        val visEnd = VisualTransform.toVisual(span.end, edits).coerceIn(visStart, textLen)
        if (visEnd <= visStart) return null

        val visHit = VisualTransform.toVisual(hitOffset, edits)
            .coerceIn(visStart, (visEnd - 1).coerceAtLeast(visStart))
        val lineBounds = computeHitLineBounds(layoutResult, visHit, visStart, visEnd)
            .translate(-scrollX.toFloat(), -scrollY.toFloat())

        if (viewportWidth > 0 && viewportHeight > 0) {
            if (lineBounds.bottom < 0f || lineBounds.top > viewportHeight ||
                lineBounds.right < 0f || lineBounds.left > viewportWidth
            ) {
                return null
            }
        }

        val attachedCoords = hostCoordinates?.takeIf { it.isAttached }
        val boundsInRoot = attachedCoords?.let {
            val tl = it.localToRoot(lineBounds.topLeft)
            val br = it.localToRoot(lineBounds.bottomRight)
            Rect(minOf(tl.x, br.x), minOf(tl.y, br.y), maxOf(tl.x, br.x), maxOf(tl.y, br.y))
        } ?: lineBounds
        val boundsInWindow = attachedCoords?.let {
            val tl = it.localToWindow(lineBounds.topLeft)
            val br = it.localToWindow(lineBounds.bottomRight)
            Rect(minOf(tl.x, br.x), minOf(tl.y, br.y), maxOf(tl.x, br.x), maxOf(tl.y, br.y))
        } ?: lineBounds

        return SpanAnchor(
            bounds = lineBounds,
            boundsInRoot = boundsInRoot,
            boundsInWindow = boundsInWindow,
            tapOffset = tapOffset ?: lineBounds.center,
            layoutDirection = layoutResult.layoutInput.layoutDirection,
        )
    }

    private fun resolveRawOffset(
        span: MarkupStyleRange,
        hitChar: Int,
        visStart: Int,
        visEnd: Int,
        edits: List<VisualEdit>,
    ): Int {
        val rawLen = span.end - span.start
        if (rawLen <= 0) return span.start
        if (visEnd - visStart == rawLen) {
            return (span.start + (hitChar - visStart)).coerceIn(span.start, span.end - 1)
        }
        var lo = span.start
        var hi = span.end - 1
        var best = span.start
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val visMid = VisualTransform.toVisual(mid, edits)
            if (visMid <= hitChar) {
                best = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return best
    }

    private fun resolveHitCharOffset(
        rawOffset: Int,
        textPos: Offset,
        layoutResult: TextLayoutResult,
        textLen: Int,
    ): Int? {
        if (rawOffset in 0 until textLen && boxContains(layoutResult.getBoundingBox(rawOffset), textPos)) {
            return rawOffset
        }
        val prev = rawOffset - 1
        if (prev in 0 until textLen && boxContains(layoutResult.getBoundingBox(prev), textPos)) {
            return prev
        }
        return null
    }

    private fun boxContains(box: Rect, point: Offset): Boolean {
        val minX = minOf(box.left, box.right) - 1f
        val maxX = maxOf(box.left, box.right) + 1f
        val minY = minOf(box.top, box.bottom)
        val maxY = maxOf(box.top, box.bottom)
        return point.x in minX..maxX && point.y in minY..maxY
    }

    private fun computeHitLineBounds(
        layoutResult: TextLayoutResult,
        hitChar: Int,
        visualStart: Int,
        visualEnd: Int,
    ): Rect {
        val textLen = layoutResult.layoutInput.text.length
        val hitLine = layoutResult.getLineForOffset(hitChar)
        val lineStart = maxOf(visualStart, layoutResult.getLineStart(hitLine)).coerceIn(0, textLen - 1)
        val lineEndExcl = minOf(visualEnd, layoutResult.getLineEnd(hitLine, visibleEnd = true))
        val lastChar = (lineEndExcl - 1).coerceIn(lineStart, (visualEnd - 1).coerceIn(lineStart, textLen - 1))

        if (lastChar - lineStart <= 256) {
            var left = Float.POSITIVE_INFINITY
            var top = Float.POSITIVE_INFINITY
            var right = Float.NEGATIVE_INFINITY
            var bottom = Float.NEGATIVE_INFINITY
            for (idx in lineStart..lastChar) {
                val box = layoutResult.getBoundingBox(idx)
                if (box.left < left) left = box.left
                if (box.top < top) top = box.top
                if (box.right > right) right = box.right
                if (box.bottom > bottom) bottom = box.bottom
            }
            if (left.isFinite()) return Rect(left, top, right, bottom)
        }

        val startBox = layoutResult.getBoundingBox(lineStart)
        val endBox = layoutResult.getBoundingBox(lastChar)
        return Rect(
            left = minOf(startBox.left, endBox.left),
            top = minOf(startBox.top, endBox.top),
            right = maxOf(startBox.right, endBox.right),
            bottom = maxOf(startBox.bottom, endBox.bottom),
        )
    }

    private fun spanHitPriority(style: MarkupStyle): Int = when (style) {
        is MarkupStyle.Mention -> 0
        is MarkupStyle.Link -> 1
        is MarkupStyle.InlineCode -> 2
        is MarkupStyle.Passthrough -> 3
        in StyleSets.allHeadings -> 5
        else -> 4
    }
}
