package com.denser.hyphen.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.takeOrElse
import androidx.compose.ui.graphics.takeOrElse
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.SpanInputDevice
import com.denser.hyphen.model.SpanTrigger
import com.denser.hyphen.state.HyphenTextState
import com.denser.hyphen.ui.style.HyphenStyleConfig
import com.denser.hyphen.ui.link.LinkEditDialog
import com.denser.hyphen.ui.interaction.HyphenInteractions
import com.denser.hyphen.ui.interaction.HyphenLinkScope
import com.denser.hyphen.ui.interaction.SpanAnchor
import com.denser.hyphen.ui.interaction.createSpanScope
import com.denser.hyphen.ui.internal.HyphenOutputTransformation
import com.denser.hyphen.ui.internal.InlineContentHost
import com.denser.hyphen.ui.internal.SpanPainterHolder
import com.denser.hyphen.ui.internal.drawSpanPainters
import com.denser.hyphen.ui.internal.writePlainTextClipboard
import com.denser.hyphen.model.TriggerState
import com.denser.hyphen.ui.internal.handleHardwareKeyEvent
import com.denser.hyphen.ui.internal.processMarkdownInput
import com.denser.hyphen.ui.internal.rememberMarkdownClipboard
import kotlinx.coroutines.launch

/**
 * A markdown-aware text editor that provides rich inline formatting, block-level styles,
 * hardware keyboard shortcuts, and clipboard serialization — all built on top of
 * [BasicTextField].
 *
 * Markdown syntax typed by the user (e.g. `**bold**`, `_italic_`, `- list item`) is
 * automatically detected and stripped from the visible text. The corresponding visual styles
 * are applied via an [androidx.compose.foundation.text.input.OutputTransformation] so the
 * underlying [HyphenTextState] always holds clean, undecorated text.
 *
 * **Link interactions**
 *
 * Pass a [HyphenInteractions] (or build one via `hyphenInteractions { ... }`) to customise
 * span taps, long-presses, hover cards, overlays, and link editing. Omit it to use the
 * built-in link UI.
 *
 * @param state The [HyphenTextState] that holds text content, spans, selection, and
 *   undo/redo history. Use [com.denser.hyphen.state.rememberHyphenTextState] to create
 *   and remember an instance.
 * @param modifier Optional [Modifier] applied to the underlying [BasicTextField].
 * @param enabled Controls the enabled state of the text field.
 * @param readOnly When `true`, the field cannot be modified but can be focused and copied.
 * @param textStyle Typographic style applied to the visible text. Defaults to 16 sp.
 * @param styleConfig Visual configuration for each [com.denser.hyphen.model.MarkupStyle].
 * @param interactions Unified interaction configuration for links, mentions, inline code,
 *   passthrough blocks, and general spans. Defaults to built-in link UI.
 * @param triggerPopup Composable content shown in a popup when a trigger (like @ or #)
 *   is active. Provides the current [TriggerState] for rendering autocomplete suggestions.
 * @param keyboardOptions Software keyboard options. Defaults to sentence capitalisation with
 *   autocorrect disabled.
 * @param lineLimits Single-line or multi-line behaviour.
 * @param scrollState Scroll state for the field content.
 * @param interactionSource Optional hoisted [MutableInteractionSource].
 * @param cursorBrush [Brush] used to paint the cursor.
 * @param decorator Optional [TextFieldDecorator] for Material3 decorations.
 * @param onTextLayout Callback invoked on text layout recalculation.
 * @param clipboardLabel Label attached to clipboard entries on copy/cut.
 * @param horizontalPadding Internal horizontal padding required to draw blockquote background and border without text overlap. Defaults to 8.dp.
 * @param layoutDirection Optional [LayoutDirection] override. When `null`, automatically inherits [LocalLayoutDirection.current] from the surrounding Compose locale (RTL / LTR).
 * @param onTextChange Callback invoked whenever the plain text changes.
 * @param onMarkdownChange Callback invoked whenever text or formatting changes, providing
 *   the serialized Markdown string.
 */
@Composable
fun HyphenBasicTextEditor(
    state: HyphenTextState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle(fontSize = 16.sp),
    styleConfig: HyphenStyleConfig = HyphenStyleConfig.system(),
    interactions: HyphenInteractions = HyphenInteractions(),
    triggerPopup: @Composable (TriggerState) -> Unit = {},
    showDefaultSuggestionsPopup: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions(
        capitalization = KeyboardCapitalization.Sentences,
        autoCorrectEnabled = false,
        keyboardType = KeyboardType.Text,
        imeAction = ImeAction.Default,
    ),
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.Default,
    scrollState: ScrollState = rememberScrollState(),
    interactionSource: MutableInteractionSource? = null,
    cursorBrush: Brush = SolidColor(
        textStyle.color.takeOrElse {
            if (isSystemInDarkTheme()) Color(0xFFE6EDF3) else Color(0xFF1F2328)
        }
    ),
    decorator: TextFieldDecorator? = null,
    onTextLayout: (Density.(getResult: () -> TextLayoutResult?) -> Unit)? = null,
    clipboardLabel: String = "Markdown Text",
    horizontalPadding: Dp = 8.dp,
    layoutDirection: LayoutDirection? = null,
    onTextChange: ((String) -> Unit)? = null,
    onMarkdownChange: ((String) -> Unit)? = null,
) {
    val rawClipboard = LocalClipboard.current
    val customClipboard = rememberMarkdownClipboard(state, clipboardLabel, styleConfig.lists.bullet.marker)
    val effectiveLayoutDirection = layoutDirection ?: LocalLayoutDirection.current
    val uriHandler = LocalUriHandler.current
    val coroutineScope = rememberCoroutineScope()
    var isPrimaryModifierPressed by remember { mutableStateOf(false) }

    LaunchedEffect(state.selection) {
        state.updateSelection(state.selection)
    }

    val currentOnTextChange by rememberUpdatedState(onTextChange)
    val currentOnMarkdownChange by rememberUpdatedState(onMarkdownChange)
    val observePlainText = onTextChange != null
    val observeMarkdown = onMarkdownChange != null

    LaunchedEffect(state, observePlainText) {
        if (!observePlainText) return@LaunchedEffect
        var previousPlainText = state.text
        snapshotFlow { state.text }.collect { current ->
            if (current != previousPlainText) {
                previousPlainText = current
                currentOnTextChange?.invoke(current)
            }
        }
    }

    LaunchedEffect(state, observeMarkdown) {
        if (!observeMarkdown) return@LaunchedEffect
        var previousMarkdown = state.toMarkdown()
        snapshotFlow {
            state.textFieldState.text
            state.spansVersion
            state.toMarkdown()
        }.collect { currentMarkdown ->
            if (currentMarkdown != previousMarkdown) {
                previousMarkdown = currentMarkdown
                currentOnMarkdownChange?.invoke(currentMarkdown)
            }
        }
    }

    CompositionLocalProvider(
        LocalClipboard provides customClipboard,
        LocalHyphenRawClipboard provides rawClipboard,
        LocalLayoutDirection provides effectiveLayoutDirection,
    ) {
        var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

        val isSingleLine = lineLimits is TextFieldLineLimits.SingleLine
        val canEdit = enabled && !readOnly
        val effectiveTextStyle = remember(textStyle) {
            textStyle.copy(fontSize = textStyle.fontSize.takeOrElse { 14.sp })
        }
        val painterHolder = remember(state) { SpanPainterHolder() }
        val outputTransformation = remember(state, painterHolder) {
            HyphenOutputTransformation(
                state = state,
                painterHolder = painterHolder,
                initialStyleConfig = styleConfig,
                initialSingleLine = isSingleLine,
            )
        }
        SideEffect {
            outputTransformation.styleConfig = styleConfig
            outputTransformation.isSingleLine = isSingleLine
        }

        val wrappedDecorator = TextFieldDecorator { innerTextField ->
            val hostContent = @Composable {
                InlineContentHost(
                    state = state,
                    painterHolder = painterHolder,
                    textLayoutResult = { textLayoutResult },
                    scrollState = scrollState,
                    isSingleLine = isSingleLine,
                    enabled = enabled,
                    readOnly = readOnly,
                    isPrimaryModifierPressed = isPrimaryModifierPressed,
                    interactions = interactions,
                    codeStyle = styleConfig.code,
                    checkboxStyle = styleConfig.lists.checkbox,
                    triggerPopup = triggerPopup,
                    showDefaultSuggestionsPopup = showDefaultSuggestionsPopup,
                    textStyle = effectiveTextStyle,
                    modifier = Modifier
                        .clipToBounds()
                        .drawSpanPainters(painterHolder, { textLayoutResult }, scrollState, horizontalPadding, isSingleLine)
                        .padding(horizontal = horizontalPadding),
                ) {
                    innerTextField()
                }
            }

            if (decorator != null) {
                decorator.Decoration {
                    hostContent()
                }
            } else {
                hostContent()
            }
        }

        BasicTextField(
            state = state.textFieldState,
            modifier = modifier
                .onPreviewKeyEvent { event ->
                    isPrimaryModifierPressed = enabled && (event.isCtrlPressed || event.isMetaPressed)
                    handleHardwareKeyEvent(
                        event = event,
                        state = state,
                        styleConfig = styleConfig,
                        canEdit = canEdit,
                        isSingleLine = isSingleLine,
                    )
                }
                .onFocusChanged { focusState ->
                    state.isFocused = focusState.isFocused
                    if (!focusState.isFocused) isPrimaryModifierPressed = false
                },
            enabled = enabled,
            readOnly = readOnly,
            textStyle = effectiveTextStyle,
            keyboardOptions = keyboardOptions,
            lineLimits = lineLimits,
            scrollState = scrollState,
            interactionSource = interactionSource,
            cursorBrush = cursorBrush,
            decorator = wrappedDecorator,
            onTextLayout = { getResult ->
                textLayoutResult = getResult()
                onTextLayout?.invoke(this, getResult)
            },
            outputTransformation = outputTransformation,
            inputTransformation = {
                processMarkdownInput(state, this)
            },
        )
    }

    val activeLink = state.activeLinkForEditing
    if (activeLink != null && enabled && !readOnly) {
        val linkStyle = activeLink.style as? MarkupStyle.Link
        if (linkStyle != null) {
            val customDialog = interactions.links.editDialogContent
            when {
                customDialog != null -> {
                    val dialogScope = createSpanScope(
                        span = activeLink,
                        overlappingSpans = listOf(activeLink),
                        trigger = SpanTrigger.Programmatic,
                        inputDevice = SpanInputDevice.Programmatic,
                        isReadOnly = readOnly,
                        anchor = SpanAnchor.empty(effectiveLayoutDirection),
                        state = state,
                        onDismiss = { state.dismissLinkEdit() },
                        onOpenOverlay = {},
                        onCopyText = { label, text ->
                            coroutineScope.launch {
                                writePlainTextClipboard(rawClipboard, label, text)
                            }
                        },
                        onFollowUrl = { url ->
                            interactions.links.onFollow?.invoke(url) ?: uriHandler.openUri(url)
                        },
                    ) as HyphenLinkScope
                    customDialog(dialogScope)
                }
                interactions.links.defaultUi -> {
                    LinkEditDialog(
                        initialText = state.textOf(activeLink),
                        initialUrl = linkStyle.url,
                        onDismiss = { state.dismissLinkEdit() },
                        onConfirm = { newText, newUrl ->
                            state.updateLink(activeLink, newText, newUrl)
                            state.dismissLinkEdit()
                        },
                    )
                }
            }
        }
    }
}