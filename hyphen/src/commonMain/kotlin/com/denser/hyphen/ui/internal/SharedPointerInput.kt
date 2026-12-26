package com.denser.hyphen.ui.internal

import androidx.compose.runtime.Immutable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntSize
import com.denser.hyphen.model.SpanInputDevice
import com.denser.hyphen.model.SpanTrigger
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Immutable
internal data class SpanPointerCallbacks(
    val enabled: Boolean,
    val hitTest: (Offset) -> SpanHitResult?,
    val canLongPress: (SpanHitResult) -> Boolean,
    val hasPrimaryModifierAction: (SpanHitResult) -> Boolean,
    val onHoverChanged: (hit: SpanHitResult?, isModifierDown: Boolean) -> Unit,
    val onTrigger: (hit: SpanHitResult, trigger: SpanTrigger, inputDevice: SpanInputDevice) -> Boolean,
)

@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.spanPointerInput(
    callbacks: SpanPointerCallbacks,
): Modifier = this then SpanPointerElement(callbacks)

@OptIn(ExperimentalComposeUiApi::class)
private data class SpanPointerElement(
    val callbacks: SpanPointerCallbacks,
) : ModifierNodeElement<SpanPointerNode>() {
    override fun create() = SpanPointerNode(callbacks)
    override fun update(node: SpanPointerNode) {
        node.callbacks = callbacks
        if (!callbacks.enabled) node.resetGestureState()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "spanPointerInput"
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private class SpanPointerNode(
    var callbacks: SpanPointerCallbacks,
) : Modifier.Node(), PointerInputModifierNode, CompositionLocalConsumerModifierNode {

    private var pressedHit: SpanHitResult? = null
    private var pressPosition = Offset.Zero
    private var pressPointerType = PointerType.Touch
    private var wasSecondaryPress = false
    private var wasPrimaryModifierPress = false
    private var draggedPastSlop = false
    private var consumedPress = false
    private var longPressTriggered = false
    private var longPressHandled = false
    private var longPressJob: Job? = null

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (pass != PointerEventPass.Initial || !callbacks.enabled) return

        val isModifierDown = pointerEvent.keyboardModifiers.isCtrlPressed ||
            pointerEvent.keyboardModifiers.isMetaPressed
        val change = pointerEvent.changes.firstOrNull()

        when (pointerEvent.type) {
            PointerEventType.Enter, PointerEventType.Move -> {
                if (change == null) return
                val activePress = pressedHit
                if (activePress == null) {
                    callbacks.onHoverChanged(callbacks.hitTest(change.position), isModifierDown)
                    return
                }

                if (longPressTriggered && longPressHandled) {
                    pointerEvent.changes.forEach { it.consume() }
                    return
                }

                val touchSlop = currentValueOf(LocalViewConfiguration).touchSlop
                if (!draggedPastSlop && (change.position - pressPosition).getDistance() > touchSlop) {
                    draggedPastSlop = true
                    cancelLongPress()
                }
            }

            PointerEventType.Exit -> {
                if (pressedHit == null) {
                    callbacks.onHoverChanged(null, isModifierDown)
                }
            }

            PointerEventType.Press -> {
                resetGestureState()
                if (change == null) return
                val hit = callbacks.hitTest(change.position) ?: run {
                    callbacks.onHoverChanged(null, isModifierDown)
                    return
                }

                pressedHit = hit
                pressPosition = change.position
                pressPointerType = change.type
                wasSecondaryPress = pointerEvent.buttons.isSecondaryPressed
                wasPrimaryModifierPress = isModifierDown && !wasSecondaryPress

                val device = pressPointerType.toSpanInputDevice()

                if (wasSecondaryPress && callbacks.canLongPress(hit)) {
                    val handled = callbacks.onTrigger(hit, SpanTrigger.SecondaryClick, device)
                    if (handled) {
                        pointerEvent.changes.forEach { it.consume() }
                        consumedPress = true
                    }
                    return
                }

                if (wasPrimaryModifierPress && callbacks.hasPrimaryModifierAction(hit)) {
                    pointerEvent.changes.forEach { it.consume() }
                    consumedPress = true
                    return
                }

                if (pressPointerType == PointerType.Touch && callbacks.canLongPress(hit)) {
                    val longPressTimeoutMs = currentValueOf(LocalViewConfiguration).longPressTimeoutMillis
                    val triggerDelayMs = (longPressTimeoutMs - 80L).coerceIn(280L, 420L)
                    longPressJob = coroutineScope.launch {
                        delay(triggerDelayMs)
                        if (!draggedPastSlop) {
                            longPressTriggered = true
                            longPressHandled = callbacks.onTrigger(hit, SpanTrigger.LongPress, device)
                        }
                        longPressJob = null
                    }
                }
            }

            PointerEventType.Release -> {
                cancelLongPress()
                val hit = pressedHit
                if (hit != null) {
                    val device = pressPointerType.toSpanInputDevice()
                    when {
                        consumedPress -> {
                            pointerEvent.changes.forEach { it.consume() }
                            if (wasPrimaryModifierPress && !draggedPastSlop) {
                                callbacks.onTrigger(hit, SpanTrigger.PrimaryModifierClick, device)
                            }
                        }
                        longPressTriggered -> {
                            if (longPressHandled) {
                                pointerEvent.changes.forEach { it.consume() }
                            }
                        }
                        !draggedPastSlop -> {
                            val trigger = if (wasPrimaryModifierPress) {
                                SpanTrigger.PrimaryModifierClick
                            } else {
                                SpanTrigger.Tap
                            }
                            if (callbacks.onTrigger(hit, trigger, device)) {
                                pointerEvent.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
                resetGestureState()
            }
        }
    }

    override fun onCancelPointerInput() = resetGestureState()

    override fun onDetach() = resetGestureState()

    private fun cancelLongPress() {
        longPressJob?.cancel()
        longPressJob = null
    }

    fun resetGestureState() {
        cancelLongPress()
        pressedHit = null
        draggedPastSlop = false
        consumedPress = false
        longPressTriggered = false
        longPressHandled = false
        wasSecondaryPress = false
        wasPrimaryModifierPress = false
    }
}

private fun PointerType.toSpanInputDevice(): SpanInputDevice = when (this) {
    PointerType.Touch -> SpanInputDevice.Touch
    PointerType.Mouse -> SpanInputDevice.Mouse
    PointerType.Stylus, PointerType.Eraser -> SpanInputDevice.Stylus
    else -> SpanInputDevice.Programmatic
}
