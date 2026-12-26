package com.denser.hyphen.ui.checkbox

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.state.HyphenTextState
import com.denser.hyphen.ui.style.CheckboxStyle

/**
 * Scroll-safe Material 3 checkbox overlaid at a task list item's collapsed prefix slot.
 * Leaves `Down` unconsumed so drags starting on a checkbox still scroll the editor, and only
 * consumes `Up` to toggle when released inside touch slop and bounds.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InlineCheckbox(
    style: MarkupStyle,
    startIndex: Int,
    state: HyphenTextState,
    textStyle: TextStyle,
    checkboxStyle: CheckboxStyle = CheckboxStyle(),
    interactive: Boolean = true,
) {
    val fontSize = textStyle.fontSize.takeIf { it.isSp } ?: 16.sp
    val ratio = fontSize.value / 16f
    val checked = style is MarkupStyle.CheckboxChecked
    val customContent = checkboxStyle.content
    var isPressed by remember { mutableStateOf(false) }
    val pressAlpha by animateFloatAsState(
        targetValue = if (isPressed) 0.22f else 0f,
        animationSpec = tween(durationMillis = if (isPressed) 120 else 180),
    )
    val indicatorColor = MaterialTheme.colorScheme.onSurface

    CompositionLocalProvider(
        LocalRippleConfiguration provides null
    ) {
        Box(
            modifier = Modifier.scale(checkboxStyle.scale * ratio),
            contentAlignment = Alignment.Center,
        ) {
            if (customContent != null) {
                customContent(checked, interactive)
            } else {
                Checkbox(
                    checked = checked,
                    onCheckedChange = null,
                    enabled = interactive,
                    colors = checkboxStyle.colors ?: CheckboxDefaults.colors(),
                )
            }

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBehind {
                        if (customContent == null && pressAlpha > 0f) {
                            drawCircle(color = indicatorColor.copy(alpha = pressAlpha), radius = size.minDimension * 0.72f)
                        }
                    }
                    .then(if (interactive) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                    .then(
                        if (interactive) {
                            Modifier.pointerInput(startIndex, state) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(
                                        requireUnconsumed = true,
                                        pass = PointerEventPass.Initial,
                                    )
                                    isPressed = true
                                    try {
                                        val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                            waitForUpOrCancellation(PointerEventPass.Initial)
                                        }
                                        if (up != null) {
                                            val moved = (up.position - down.position).getDistance()
                                            val inBounds = up.position.x in 0f..size.width.toFloat() &&
                                                up.position.y in 0f..size.height.toFloat()
                                            if (moved <= viewConfiguration.touchSlop && inBounds) {
                                                up.consume()
                                                state.toggleCheckbox(startIndex)
                                            }
                                        }
                                    } finally {
                                        isPressed = false
                                    }
                                }
                            }
                        } else {
                            Modifier
                        }
                    )
            )
        }
    }
}
