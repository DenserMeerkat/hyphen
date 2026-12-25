package com.denser.hyphen.ui.interaction

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

@Composable
fun HyphenSpanPopover(
    onDismiss: () -> Unit = {},
    focusable: Boolean = true,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val screenPaddingPx = with(density) { 8.dp.roundToPx() }
    val verticalGapPx = with(density) { 6.dp.roundToPx() }

    val positionProvider = remember(screenPaddingPx, verticalGapPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val maxX = (windowSize.width - popupContentSize.width - screenPaddingPx)
                    .coerceAtLeast(screenPaddingPx)
                val x = (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2)
                    .coerceIn(minOf(screenPaddingPx, maxX), maxX)

                val maxY = (windowSize.height - popupContentSize.height - screenPaddingPx)
                    .coerceAtLeast(screenPaddingPx)
                val yBelow = anchorBounds.bottom + verticalGapPx
                val yAbove = anchorBounds.top - popupContentSize.height - verticalGapPx
                val y = when {
                    yBelow + popupContentSize.height <= windowSize.height - screenPaddingPx -> yBelow
                    yAbove >= screenPaddingPx -> yAbove
                    else -> yBelow.coerceIn(minOf(screenPaddingPx, maxY), maxY)
                }

                return IntOffset(x, y)
            }
        }
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            focusable = focusable,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
        content = content,
    )
}
