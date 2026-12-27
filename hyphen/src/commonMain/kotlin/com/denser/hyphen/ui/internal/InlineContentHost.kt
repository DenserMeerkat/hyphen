package com.denser.hyphen.ui.internal

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.SpanInputDevice
import com.denser.hyphen.model.SpanTrigger
import com.denser.hyphen.model.TriggerState
import com.denser.hyphen.state.HyphenTextState
import com.denser.hyphen.ui.LocalHyphenRawClipboard
import com.denser.hyphen.ui.checkbox.InlineCheckbox
import com.denser.hyphen.ui.interaction.HyphenGenericSpanScope
import com.denser.hyphen.ui.interaction.HyphenInlineCodeScope
import com.denser.hyphen.ui.interaction.HyphenInteractions
import com.denser.hyphen.ui.interaction.HyphenLinkScope
import com.denser.hyphen.ui.interaction.HyphenMentionScope
import com.denser.hyphen.ui.interaction.HyphenPassthroughScope
import com.denser.hyphen.ui.interaction.HyphenSpanPopover
import com.denser.hyphen.ui.interaction.HyphenSpanScope
import com.denser.hyphen.ui.interaction.SpanAnchor
import com.denser.hyphen.ui.interaction.createSpanScope
import com.denser.hyphen.ui.link.LinkDropdown
import com.denser.hyphen.ui.style.CheckboxStyle
import com.denser.hyphen.ui.style.CodeStyles
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun InlineContentHost(
    state: HyphenTextState,
    painterHolder: SpanPainterHolder,
    textLayoutResult: () -> TextLayoutResult?,
    scrollState: ScrollState,
    isSingleLine: Boolean,
    enabled: Boolean,
    readOnly: Boolean,
    isPrimaryModifierPressed: Boolean,
    interactions: HyphenInteractions,
    codeStyle: CodeStyles,
    checkboxStyle: CheckboxStyle,
    triggerPopup: @Composable (TriggerState) -> Unit,
    showDefaultSuggestionsPopup: Boolean,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val rawClipboard = LocalHyphenRawClipboard.current ?: LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()

    var hoveredHit by remember(state) { mutableStateOf<SpanHitResult?>(null) }
    var activeHover by remember(state) { mutableStateOf<SpanHitResult?>(null) }
    var pointerModifierDown by remember { mutableStateOf(false) }
    var hostCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var textSpaceTap by remember(state) { mutableStateOf<Pair<MarkupStyleRange, Offset>?>(null) }

    val effectiveModifierDown = isPrimaryModifierPressed || pointerModifierDown
    val currentReadOnly by rememberUpdatedState(readOnly)
    val currentInteractions by rememberUpdatedState(interactions)
    val currentHostCoordinates by rememberUpdatedState(hostCoordinates)
    val currentViewportSize by rememberUpdatedState(viewportSize)

    val onCopyText: (String, String) -> Unit = remember(rawClipboard, coroutineScope) {
        { label, text ->
            coroutineScope.launch {
                writePlainTextClipboard(rawClipboard, label, text)
            }
        }
    }

    val linkActive = interactions.links.defaultUi || interactions.links.hasAnyHandler || interactions.onEvent != null
    val mentionActive = interactions.mentions.hasAnyHandler || interactions.onEvent != null
    val inlineCodeActive = interactions.inlineCode.hasAnyHandler || interactions.onEvent != null
    val passthroughActive = interactions.passthrough.hasAnyHandler || interactions.onEvent != null
    val otherActive = interactions.other.hasAnyHandler || interactions.onEvent != null

    val candidateSpans = remember(
        state.spansVersion,
        linkActive,
        mentionActive,
        inlineCodeActive,
        passthroughActive,
        otherActive,
    ) {
        state.spans.filter { span ->
            when (span.style) {
                is MarkupStyle.CheckboxChecked, is MarkupStyle.CheckboxUnchecked -> false
                is MarkupStyle.Link -> linkActive
                is MarkupStyle.Mention -> mentionActive
                is MarkupStyle.InlineCode -> inlineCodeActive
                is MarkupStyle.Passthrough -> passthroughActive
                else -> otherActive
            }
        }
    }

    val activeRequest = state.activeSpanInteraction
    val activeHasOverlay = activeRequest != null && hasOverlay(activeRequest.span, interactions)
    var overlayWasVisible by remember(state, activeRequest) { mutableStateOf(false) }

    LaunchedEffect(state.spansVersion, enabled) {
        if (!enabled) {
            state.dismissSpanInteraction()
            hoveredHit = null
            activeHover = null
            textSpaceTap = null
            return@LaunchedEffect
        }
        val currentSpans = state.spans
        if (state.activeSpanInteraction != null && state.activeSpanInteraction!!.span !in currentSpans) {
            state.dismissSpanInteraction()
        }
        if (hoveredHit != null && hoveredHit!!.span !in currentSpans) {
            hoveredHit = null
        }
        if (activeHover != null && activeHover!!.span !in currentSpans) {
            activeHover = null
        }
    }

    LaunchedEffect(activeRequest) {
        if (activeRequest == null) {
            textSpaceTap = null
        }
    }

    LaunchedEffect(hoveredHit?.span, activeRequest, interactions.hoverDelayMillis) {
        val candidate = hoveredHit
        if (candidate == null || activeRequest != null || !hasHover(candidate.span, currentInteractions)) {
            activeHover = null
            return@LaunchedEffect
        }
        delay(currentInteractions.hoverDelayMillis)
        activeHover = hoveredHit
    }

    fun isLineVisible(lineTop: Float, lineBottom: Float): Boolean {
        val vh = viewportSize.height
        if (vh <= 0) return true
        val sy = if (isSingleLine) 0 else scrollState.value
        return lineBottom >= sy && lineTop <= sy + vh
    }

    fun isVisible(span: MarkupStyleRange, hitOffset: Int): Boolean {
        val layout = textLayoutResult() ?: return true
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return true
        val sx = if (isSingleLine) scrollState.value else 0
        val sy = if (isSingleLine) 0 else scrollState.value
        return SpanHitTester.computeAnchorForSpan(
            span = span,
            hitOffset = hitOffset,
            layoutResult = layout,
            scrollX = sx,
            scrollY = sy,
            state = state,
            hostCoordinates = hostCoordinates,
            viewportWidth = viewportSize.width,
            viewportHeight = viewportSize.height,
        ) != null
    }

    val isActiveOverlayVisible by remember(activeRequest, activeHasOverlay, state, isSingleLine) {
        derivedStateOf {
            if (activeRequest == null || !activeHasOverlay) true
            else isVisible(activeRequest.span, activeRequest.hitOffset)
        }
    }

    LaunchedEffect(activeRequest, activeHasOverlay, isActiveOverlayVisible) {
        if (activeRequest == null || !activeHasOverlay) {
            overlayWasVisible = false
            return@LaunchedEffect
        }
        if (isActiveOverlayVisible) {
            overlayWasVisible = true
        } else if (overlayWasVisible || activeRequest.trigger != SpanTrigger.Programmatic) {
            state.dismissSpanInteraction()
        }
    }

    val isHoverVisible by remember(activeHover, state, isSingleLine) {
        derivedStateOf {
            val hover = activeHover ?: return@derivedStateOf true
            isVisible(hover.span, hover.hitOffset)
        }
    }

    LaunchedEffect(activeHover, isHoverVisible) {
        if (activeHover != null && !isHoverVisible) {
            activeHover = null
        }
    }

    fun buildScope(
        span: MarkupStyleRange,
        overlappingSpans: List<MarkupStyleRange>,
        hitOffset: Int,
        trigger: SpanTrigger,
        inputDevice: SpanInputDevice,
        anchor: SpanAnchor,
        onDismiss: () -> Unit,
    ): HyphenSpanScope<MarkupStyle> = createSpanScope(
        span = span,
        overlappingSpans = overlappingSpans,
        trigger = trigger,
        inputDevice = inputDevice,
        isReadOnly = currentReadOnly,
        anchor = anchor,
        state = state,
        onDismiss = onDismiss,
        onOpenOverlay = {
            activeHover = null
            state.openSpanInteraction(
                span = span,
                trigger = trigger,
                inputDevice = inputDevice,
                overlappingSpans = overlappingSpans,
                hitOffset = hitOffset,
            )
        },
        onCopyText = onCopyText,
        onFollowUrl = { url ->
            currentInteractions.links.onFollow?.invoke(url) ?: uriHandler.openUri(url)
        },
    )

    fun dispatchTrigger(
        hit: SpanHitResult,
        trigger: SpanTrigger,
        inputDevice: SpanInputDevice,
    ): Boolean {
        activeHover = null
        val sx = if (isSingleLine) scrollState.value else 0
        val sy = if (isSingleLine) 0 else scrollState.value
        textSpaceTap = hit.span to Offset(hit.anchor.tapOffset.x + sx, hit.anchor.tapOffset.y + sy)

        val scope = buildScope(
            span = hit.span,
            overlappingSpans = hit.overlappingSpans,
            hitOffset = hit.hitOffset,
            trigger = trigger,
            inputDevice = inputDevice,
            anchor = hit.anchor,
            onDismiss = { state.dismissSpanInteraction() },
        )
        val cfg = currentInteractions

        return when (trigger) {
            SpanTrigger.Hover, SpanTrigger.Programmatic -> false

            SpanTrigger.PrimaryModifierClick -> {
                if (invokeTapHandler(scope, cfg)) true
                else if (scope is HyphenLinkScope && (cfg.links.defaultUi || cfg.links.onFollow != null)) {
                    scope.follow()
                    scope.url.isNotBlank()
                } else false
            }

            SpanTrigger.Tap -> {
                if (invokeTapHandler(scope, cfg)) true
                else if (scope is HyphenLinkScope && scope.isReadOnly &&
                    (cfg.links.defaultUi || cfg.links.onFollow != null)
                ) {
                    if (scope.url.isNotBlank()) scope.follow()
                    else if (hasOverlay(scope.span, cfg)) scope.openOverlay()
                    true
                } else false
            }

            SpanTrigger.SecondaryClick, SpanTrigger.LongPress -> {
                val handledByCallback = when (scope) {
                    is HyphenLinkScope -> cfg.links.onLongPress?.invoke(scope) == true
                    is HyphenMentionScope -> cfg.mentions.onLongPress?.invoke(scope) == true
                    is HyphenInlineCodeScope -> cfg.inlineCode.onLongPress?.invoke(scope) == true
                    is HyphenPassthroughScope -> cfg.passthrough.onLongPress?.invoke(scope) == true
                    is HyphenGenericSpanScope -> cfg.other.onLongPress?.invoke(scope) == true
                } || cfg.onEvent?.invoke(scope) == true

                when {
                    handledByCallback -> true
                    hasOverlay(scope.span, cfg) -> {
                        scope.openOverlay()
                        true
                    }
                    else -> false
                }
            }
        }
    }

    val showHandCursor = enabled && hoveredHit != null && shouldShowHandCursor(
        span = hoveredHit!!.span,
        isModifierDown = effectiveModifierDown,
        isReadOnly = readOnly,
        interactions = interactions,
    )

    val fenceRevealByKey by remember(state, isSingleLine, codeStyle.showLanguagePicker) {
        derivedStateOf {
            computeFenceRevealMap(state, codeStyle.showLanguagePicker, isSingleLine)
        }
    }

    val pointerCallbacks = remember(state, candidateSpans, enabled, isSingleLine, scrollState) {
        SpanPointerCallbacks(
            enabled = enabled,
            hitTest = { localPos ->
                val layout = textLayoutResult() ?: return@SpanPointerCallbacks null
                val sx = if (isSingleLine) scrollState.value else 0
                val sy = if (isSingleLine) 0 else scrollState.value
                SpanHitTester.findSpanAt(
                    localPos = localPos,
                    layoutResult = layout,
                    scrollX = sx,
                    scrollY = sy,
                    state = state,
                    candidates = candidateSpans,
                    hostCoordinates = currentHostCoordinates,
                    viewportWidth = currentViewportSize.width,
                    viewportHeight = currentViewportSize.height,
                )
            },
            canLongPress = { hit -> selectionAllowsSpanAction(state, hit.span) },
            hasPrimaryModifierAction = { hit ->
                hasPrimaryModifierAction(hit.span, currentInteractions)
            },
            onHoverChanged = { hit, modDown ->
                hoveredHit = hit
                pointerModifierDown = modDown
            },
            onTrigger = { hit, trigger, inputDevice -> dispatchTrigger(hit, trigger, inputDevice) },
        )
    }

    SubcomposeLayout(
        modifier = modifier
            .onGloballyPositioned { hostCoordinates = it }
            .onSizeChanged { viewportSize = it }
            .pointerHoverIcon(
                icon = if (showHandCursor) PointerIcon.Hand else PointerIcon.Text,
                overrideDescendants = showHandCursor,
            )
            .spanPointerInput(pointerCallbacks),
    ) { constraints ->
        val standardConstraints = constraints.copy(minWidth = 0, minHeight = 0)

        val contentMeasurables = subcompose("content", content)
        val contentPlaceable = contentMeasurables.first().measure(constraints)

        val layoutResult = textLayoutResult()
        val vpHeight = viewportSize.height
        val cullVertically = !isSingleLine && layoutResult != null && vpHeight > 0 && layoutResult.size.height > vpHeight
        val measureScrollY = if (cullVertically) scrollState.value else 0

        val visualIndex = if (layoutResult != null) {
            val cached = painterHolder.visualIndex
            if (cached != null &&
                painterHolder.visualIndexSpansVersion == state.spansVersion &&
                painterHolder.visualIndexRawTextLen == state.textFieldState.text.length
            ) {
                cached
            } else {
                VisualTransform.buildIndex(state.textFieldState.text, state.spans)
            }
        } else null

        var checkboxPlaceables: MutableList<Pair<MarkupStyleRange, androidx.compose.ui.layout.Placeable>>? = null
        if (layoutResult != null && visualIndex != null) {
            val textLen = layoutResult.layoutInput.text.length
            val spans = state.spans
            var checkboxOrdinal = 0
            for (i in spans.indices) {
                val span = spans[i]
                val style = span.style
                if (style !is MarkupStyle.CheckboxChecked && style !is MarkupStyle.CheckboxUnchecked) continue
                val ordinal = checkboxOrdinal++
                if (cullVertically && textLen > 0) {
                    val visIdx = visualIndex.toVisual(span.start).coerceIn(0, textLen - 1)
                    val line = layoutResult.getLineForOffset(visIdx)
                    if (layoutResult.getLineBottom(line) < measureScrollY ||
                        layoutResult.getLineTop(line) > measureScrollY + vpHeight
                    ) {
                        continue
                    }
                }
                val key = "cb_$ordinal"
                val measurables = subcompose(key) {
                    InlineCheckbox(
                        style = style,
                        startIndex = span.start,
                        state = state,
                        textStyle = textStyle,
                        checkboxStyle = checkboxStyle,
                        interactive = enabled && !readOnly,
                    )
                }
                for (m in measurables) {
                    if (checkboxPlaceables == null) checkboxPlaceables = ArrayList()
                    checkboxPlaceables.add(span to m.measure(standardConstraints))
                }
            }
        }

        val codeChromeSlots = if (!isSingleLine && layoutResult != null && visualIndex != null) {
            subcomposeCodeBlockChrome(
                state = state,
                layoutResult = layoutResult,
                visualIndex = visualIndex,
                codeStyle = codeStyle,
                interactions = currentInteractions.codeBlock,
                fenceRevealByKey = fenceRevealByKey,
                scrollY = measureScrollY,
                viewportHeight = vpHeight,
                cullVertically = cullVertically,
                enabled = enabled,
                readOnly = readOnly,
                isLineVisible = ::isLineVisible,
                onCopyText = onCopyText,
            )
        } else emptyList()

        val triggerState = state.activeTrigger
        val triggerPopupContent = if (showDefaultSuggestionsPopup && triggerState != null && layoutResult != null) {
            subcompose("trigger_popup") {
                Box(Modifier.size(0.dp)) {
                    HyphenSpanPopover(
                        onDismiss = { state.updateActiveTrigger(null) },
                        focusable = false,
                    ) {
                        Box(Modifier.heightIn(max = 300.dp)) {
                            triggerPopup(triggerState)
                        }
                    }
                }
            }
        } else null

        val overlayMeasurables = if (activeRequest != null && activeHasOverlay && layoutResult != null) {
            subcompose("span_popover") {
                Box(Modifier.fillMaxSize()) {
                    val sx = if (isSingleLine) scrollState.value else 0
                    val sy = if (isSingleLine) 0 else scrollState.value
                    val scope = remember(activeRequest, state.text, state.spansVersion, hostCoordinates) {
                        val tap = textSpaceTap?.takeIf { it.first == activeRequest.span }?.second
                            ?.let { Offset(it.x - sx, it.y - sy) }
                        val anchor = SpanHitTester.computeAnchorForSpan(
                            span = activeRequest.span,
                            hitOffset = activeRequest.hitOffset,
                            layoutResult = layoutResult,
                            scrollX = sx,
                            scrollY = sy,
                            state = state,
                            hostCoordinates = hostCoordinates,
                            tapOffset = tap,
                        ) ?: SpanAnchor.empty(layoutResult.layoutInput.layoutDirection)
                        buildScope(
                            span = activeRequest.span,
                            overlappingSpans = activeRequest.overlappingSpans,
                            hitOffset = activeRequest.hitOffset,
                            trigger = activeRequest.trigger,
                            inputDevice = activeRequest.inputDevice,
                            anchor = anchor,
                            onDismiss = { state.dismissSpanInteraction() },
                        )
                    }
                    RenderSpanOverlay(scope = scope, interactions = currentInteractions)
                }
            }
        } else null

        val hoverState = if (activeRequest == null) activeHover else null
        val hoverMeasurables = if (hoverState != null && layoutResult != null) {
            subcompose("span_hover") {
                Box(Modifier.fillMaxSize()) {
                    val sx = if (isSingleLine) scrollState.value else 0
                    val sy = if (isSingleLine) 0 else scrollState.value
                    val scope = remember(hoverState, state.text, state.spansVersion, hostCoordinates) {
                        val anchor = SpanHitTester.computeAnchorForSpan(
                            span = hoverState.span,
                            hitOffset = hoverState.hitOffset,
                            layoutResult = layoutResult,
                            scrollX = sx,
                            scrollY = sy,
                            state = state,
                            hostCoordinates = hostCoordinates,
                            tapOffset = hoverState.anchor.tapOffset,
                        ) ?: hoverState.anchor
                        buildScope(
                            span = hoverState.span,
                            overlappingSpans = hoverState.overlappingSpans,
                            hitOffset = hoverState.hitOffset,
                            trigger = SpanTrigger.Hover,
                            inputDevice = SpanInputDevice.Mouse,
                            anchor = anchor,
                            onDismiss = { activeHover = null },
                        )
                    }
                    HyphenSpanPopover(
                        onDismiss = { activeHover = null },
                        focusable = false,
                    ) {
                        RenderSpanHover(scope = scope, interactions = currentInteractions)
                    }
                }
            }
        } else null

        layout(contentPlaceable.width, contentPlaceable.height) {
            contentPlaceable.placeRelative(0, 0)

            if (layoutResult != null && visualIndex != null) {
                val scrollX = if (isSingleLine) scrollState.value else 0
                val scrollY = if (isSingleLine) 0 else scrollState.value
                val textLen = layoutResult.layoutInput.text.length

                checkboxPlaceables?.forEach { (span, placeable) ->
                    if (textLen == 0) return@forEach
                    val transformedIndex = visualIndex.toVisual(span.start).coerceIn(0, textLen - 1)
                    val boundingBox = layoutResult.getBoundingBox(transformedIndex)
                    val isRtlPara = layoutResult.getParagraphDirection(transformedIndex) == ResolvedTextDirection.Rtl

                    val line = layoutResult.getLineForOffset(transformedIndex)
                    val lineTop = layoutResult.getLineTop(line)
                    val lineBottom = layoutResult.getLineBottom(line)
                    val baseline = layoutResult.getLineBaseline(line)
                    val fontSizePx = if (textStyle.fontSize.isSp) textStyle.fontSize.toPx() else null
                    val centerY = if (fontSizePx != null) {
                        (baseline - fontSizePx * 0.35f).coerceIn(lineTop, lineBottom)
                    } else {
                        (lineTop + lineBottom) / 2f
                    }
                    val cbX = if (isRtlPara) {
                        (boundingBox.right - placeable.width).roundToInt().coerceAtLeast(0)
                    } else {
                        boundingBox.left.roundToInt().coerceAtLeast(0)
                    }
                    val y = (centerY - placeable.height / 2f).roundToInt() - scrollY
                    placeable.place(cbX - scrollX, y)
                }

                for (slot in codeChromeSlots) {
                    slot.placeable.place(slot.x - scrollX, slot.y - scrollY)
                }

                if (triggerState != null && triggerPopupContent != null && textLen > 0) {
                    val transformedIndex = visualIndex.toVisual(triggerState.startIndex).coerceIn(0, textLen - 1)
                    val boundingBox = layoutResult.getBoundingBox(transformedIndex)

                    val x = boundingBox.left.roundToInt() - scrollX
                    val y = boundingBox.top.roundToInt() - scrollY
                    val lineHeight = (boundingBox.bottom - boundingBox.top).roundToInt().coerceAtLeast(0)

                    triggerPopupContent.forEach { measurable ->
                        val placeable = measurable.measure(Constraints.fixed(0, lineHeight))
                        placeable.place(x, y)
                    }
                }

                fun placeAnchored(
                    measurables: List<Measurable>?,
                    span: MarkupStyleRange,
                    hitOffset: Int,
                ) {
                    if (measurables == null) return
                    val anchor = SpanHitTester.computeAnchorForSpan(
                        span = span,
                        hitOffset = hitOffset,
                        layoutResult = layoutResult,
                        scrollX = scrollX,
                        scrollY = scrollY,
                        state = state,
                        hostCoordinates = currentHostCoordinates,
                    ) ?: return
                    val bounds = anchor.bounds
                    val w = bounds.width.coerceAtLeast(1f).roundToInt()
                    val h = bounds.height.coerceAtLeast(1f).roundToInt()
                    val x = bounds.left.roundToInt()
                    val y = bounds.top.roundToInt()
                    measurables.forEach { measurable ->
                        measurable.measure(Constraints.fixed(w, h)).place(x, y)
                    }
                }

                if (activeRequest != null && activeHasOverlay) {
                    placeAnchored(overlayMeasurables, activeRequest.span, activeRequest.hitOffset)
                }

                if (hoverState != null) {
                    placeAnchored(hoverMeasurables, hoverState.span, hoverState.hitOffset)
                }
            }
        }
    }
}

@Composable
private fun RenderSpanOverlay(
    scope: HyphenSpanScope<MarkupStyle>,
    interactions: HyphenInteractions,
) {
    when (scope) {
        is HyphenLinkScope -> {
            val custom = interactions.links.overlayContent
            if (custom != null) custom(scope)
            else if (interactions.links.defaultUi) LinkDropdown(scope)
        }
        is HyphenMentionScope -> interactions.mentions.overlayContent?.invoke(scope)
        is HyphenInlineCodeScope -> interactions.inlineCode.overlayContent?.invoke(scope)
        is HyphenPassthroughScope -> interactions.passthrough.overlayContent?.invoke(scope)
        is HyphenGenericSpanScope -> interactions.other.overlayContent?.invoke(scope)
    }
}

@Composable
private fun RenderSpanHover(
    scope: HyphenSpanScope<MarkupStyle>,
    interactions: HyphenInteractions,
) {
    when (scope) {
        is HyphenLinkScope -> interactions.links.hoverContent?.invoke(scope)
        is HyphenMentionScope -> interactions.mentions.hoverContent?.invoke(scope)
        is HyphenInlineCodeScope -> interactions.inlineCode.hoverContent?.invoke(scope)
        is HyphenPassthroughScope -> interactions.passthrough.hoverContent?.invoke(scope)
        is HyphenGenericSpanScope -> interactions.other.hoverContent?.invoke(scope)
    }
}

private fun selectionAllowsSpanAction(state: HyphenTextState, span: MarkupStyleRange): Boolean {
    if (state.selection.collapsed) return true
    val selMin = minOf(state.selection.start, state.selection.end)
    val selMax = maxOf(state.selection.start, state.selection.end)
    return selMin >= span.start && selMax <= span.end
}

private fun hasOverlay(span: MarkupStyleRange, interactions: HyphenInteractions): Boolean =
    when (span.style) {
        is MarkupStyle.Link -> interactions.links.overlayContent != null || interactions.links.defaultUi
        is MarkupStyle.Mention -> interactions.mentions.overlayContent != null
        is MarkupStyle.InlineCode -> interactions.inlineCode.overlayContent != null
        is MarkupStyle.Passthrough -> interactions.passthrough.overlayContent != null
        else -> interactions.other.overlayContent != null
    }

private fun hasHover(span: MarkupStyleRange, interactions: HyphenInteractions): Boolean =
    when (span.style) {
        is MarkupStyle.Link -> interactions.links.hoverContent != null
        is MarkupStyle.Mention -> interactions.mentions.hoverContent != null
        is MarkupStyle.InlineCode -> interactions.inlineCode.hoverContent != null
        is MarkupStyle.Passthrough -> interactions.passthrough.hoverContent != null
        else -> interactions.other.hoverContent != null
    }

private fun invokeTapHandler(
    scope: HyphenSpanScope<MarkupStyle>,
    cfg: HyphenInteractions,
): Boolean {
    val handled = when (scope) {
        is HyphenLinkScope -> cfg.links.onTap?.invoke(scope) == true
        is HyphenMentionScope -> cfg.mentions.onTap?.invoke(scope) == true
        is HyphenInlineCodeScope -> cfg.inlineCode.onTap?.invoke(scope) == true
        is HyphenPassthroughScope -> cfg.passthrough.onTap?.invoke(scope) == true
        is HyphenGenericSpanScope -> cfg.other.onTap?.invoke(scope) == true
    }
    return handled || cfg.onEvent?.invoke(scope) == true
}

private fun hasTapHandler(span: MarkupStyleRange, interactions: HyphenInteractions): Boolean =
    interactions.onEvent != null || when (span.style) {
        is MarkupStyle.Link -> interactions.links.onTap != null
        is MarkupStyle.Mention -> interactions.mentions.onTap != null
        is MarkupStyle.InlineCode -> interactions.inlineCode.onTap != null
        is MarkupStyle.Passthrough -> interactions.passthrough.onTap != null
        else -> interactions.other.onTap != null
    }

private fun hasPrimaryModifierAction(span: MarkupStyleRange, interactions: HyphenInteractions): Boolean =
    hasTapHandler(span, interactions) ||
        (span.style is MarkupStyle.Link && (interactions.links.defaultUi || interactions.links.onFollow != null))

private fun shouldShowHandCursor(
    span: MarkupStyleRange,
    isModifierDown: Boolean,
    isReadOnly: Boolean,
    interactions: HyphenInteractions,
): Boolean = hasTapHandler(span, interactions) ||
    (span.style is MarkupStyle.Link && (isModifierDown || isReadOnly))
