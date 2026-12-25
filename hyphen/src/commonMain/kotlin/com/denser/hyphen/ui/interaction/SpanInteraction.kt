package com.denser.hyphen.ui.interaction

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.SpanInputDevice
import com.denser.hyphen.model.SpanTrigger
import com.denser.hyphen.state.HyphenTextState
import com.denser.hyphen.ui.style.CodeChipStyle

@Immutable
data class SpanAnchor(
    val bounds: Rect,
    val boundsInRoot: Rect = bounds,
    val boundsInWindow: Rect = bounds,
    val tapOffset: Offset = bounds.center,
    val layoutDirection: LayoutDirection = LayoutDirection.Ltr,
) {
    companion object {
        fun empty(layoutDirection: LayoutDirection = LayoutDirection.Ltr) =
            SpanAnchor(Rect.Zero, Rect.Zero, Rect.Zero, Offset.Zero, layoutDirection)
    }
}

enum class PassthroughKind {
    CodeFence,
    Table,
    Image,
    BadgeLink,
    HorizontalRule,
    HtmlBlock,
    ReferenceLink,
    Other,
}

sealed class HyphenSpanScope<out S : MarkupStyle>(
    val span: MarkupStyleRange,
    val style: S,
    val displayText: String,
    val rawMarkdown: String,
    val overlappingSpans: List<MarkupStyleRange>,
    val trigger: SpanTrigger,
    val inputDevice: SpanInputDevice,
    val isReadOnly: Boolean,
    val anchor: SpanAnchor,
    val state: HyphenTextState,
    private val onDismiss: () -> Unit,
    private val onOpenOverlay: () -> Unit,
    private val onCopyText: (label: String, text: String) -> Unit,
) {
    val range: TextRange get() = TextRange(span.start, span.end)

    fun dismiss() = onDismiss()

    fun openOverlay() = onOpenOverlay()

    fun copy(text: String = displayText, label: String = "Text") {
        onCopyText(label, text)
    }

    fun replaceText(newText: String, keepStyle: Boolean = false) {
        state.replaceSpanText(span, newText, keepStyle)
        onDismiss()
    }

    fun removeStyle() {
        state.removeSpan(span)
        onDismiss()
    }

    fun delete() {
        state.replaceSpanText(span, "", keepStyle = false)
        onDismiss()
    }
}

class HyphenLinkScope internal constructor(
    span: MarkupStyleRange,
    style: MarkupStyle.Link,
    displayText: String,
    rawMarkdown: String,
    overlappingSpans: List<MarkupStyleRange>,
    trigger: SpanTrigger,
    inputDevice: SpanInputDevice,
    isReadOnly: Boolean,
    anchor: SpanAnchor,
    state: HyphenTextState,
    onDismiss: () -> Unit,
    onOpenOverlay: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
    private val onFollowUrl: (String) -> Unit,
) : HyphenSpanScope<MarkupStyle.Link>(
    span, style, displayText, rawMarkdown, overlappingSpans, trigger, inputDevice,
    isReadOnly, anchor, state, onDismiss, onOpenOverlay, onCopyText,
) {
    val url: String get() = style.url

    fun follow() {
        if (url.isNotBlank()) onFollowUrl(url)
    }

    fun edit() {
        dismiss()
        state.editLink(span)
    }

    fun update(newText: String = displayText, newUrl: String = url) {
        state.updateLink(span, newText, newUrl)
        dismiss()
    }

    fun unlink() = removeStyle()

    fun copyUrl() {
        if (url.isNotBlank()) copy(text = url, label = "URL")
    }
}

class HyphenMentionScope internal constructor(
    span: MarkupStyleRange,
    style: MarkupStyle.Mention,
    displayText: String,
    rawMarkdown: String,
    overlappingSpans: List<MarkupStyleRange>,
    trigger: SpanTrigger,
    inputDevice: SpanInputDevice,
    isReadOnly: Boolean,
    anchor: SpanAnchor,
    state: HyphenTextState,
    onDismiss: () -> Unit,
    onOpenOverlay: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
) : HyphenSpanScope<MarkupStyle.Mention>(
    span, style, displayText, rawMarkdown, overlappingSpans, trigger, inputDevice,
    isReadOnly, anchor, state, onDismiss, onOpenOverlay, onCopyText,
) {
    val id: String get() = style.id
    val scheme: String get() = style.scheme
    val originalDisplay: String get() = style.display

    fun replaceMention(
        newDisplay: String,
        newScheme: String = scheme,
        newId: String = id,
    ) {
        state.replaceMention(span, newDisplay, newScheme, newId)
        dismiss()
    }

    fun copyId() {
        if (id.isNotBlank()) copy(text = id, label = "Mention ID")
    }
}

class HyphenInlineCodeScope internal constructor(
    span: MarkupStyleRange,
    style: MarkupStyle.InlineCode,
    displayText: String,
    rawMarkdown: String,
    overlappingSpans: List<MarkupStyleRange>,
    trigger: SpanTrigger,
    inputDevice: SpanInputDevice,
    isReadOnly: Boolean,
    anchor: SpanAnchor,
    state: HyphenTextState,
    onDismiss: () -> Unit,
    onOpenOverlay: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
) : HyphenSpanScope<MarkupStyle.InlineCode>(
    span, style, displayText, rawMarkdown, overlappingSpans, trigger, inputDevice,
    isReadOnly, anchor, state, onDismiss, onOpenOverlay, onCopyText,
) {
    val code: String get() = displayText

    fun copyCode() = copy(text = code, label = "Code")
}

class HyphenPassthroughScope internal constructor(
    span: MarkupStyleRange,
    style: MarkupStyle.Passthrough,
    displayText: String,
    rawMarkdown: String,
    overlappingSpans: List<MarkupStyleRange>,
    trigger: SpanTrigger,
    inputDevice: SpanInputDevice,
    isReadOnly: Boolean,
    anchor: SpanAnchor,
    state: HyphenTextState,
    onDismiss: () -> Unit,
    onOpenOverlay: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
) : HyphenSpanScope<MarkupStyle.Passthrough>(
    span, style, displayText, rawMarkdown, overlappingSpans, trigger, inputDevice,
    isReadOnly, anchor, state, onDismiss, onOpenOverlay, onCopyText,
) {
    val kind: PassthroughKind get() = classifyPassthrough(rawMarkdown)

    fun copyRaw() = copy(text = rawMarkdown, label = "Markdown")
}

class HyphenGenericSpanScope internal constructor(
    span: MarkupStyleRange,
    style: MarkupStyle,
    displayText: String,
    rawMarkdown: String,
    overlappingSpans: List<MarkupStyleRange>,
    trigger: SpanTrigger,
    inputDevice: SpanInputDevice,
    isReadOnly: Boolean,
    anchor: SpanAnchor,
    state: HyphenTextState,
    onDismiss: () -> Unit,
    onOpenOverlay: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
) : HyphenSpanScope<MarkupStyle>(
    span, style, displayText, rawMarkdown, overlappingSpans, trigger, inputDevice,
    isReadOnly, anchor, state, onDismiss, onOpenOverlay, onCopyText,
)

@Immutable
data class SpanHandler<T : HyphenSpanScope<*>>(
    val onTap: ((T) -> Boolean)? = null,
    val onLongPress: ((T) -> Boolean)? = null,
    val overlayContent: (@Composable (T) -> Unit)? = null,
    val hoverContent: (@Composable (T) -> Unit)? = null,
) {
    internal val hasAnyHandler: Boolean
        get() = onTap != null || onLongPress != null || overlayContent != null || hoverContent != null
}

@Immutable
data class LinkInteractions(
    val onFollow: ((url: String) -> Unit)? = null,
    val onTap: ((HyphenLinkScope) -> Boolean)? = null,
    val onLongPress: ((HyphenLinkScope) -> Boolean)? = null,
    val overlayContent: (@Composable (HyphenLinkScope) -> Unit)? = null,
    val hoverContent: (@Composable (HyphenLinkScope) -> Unit)? = null,
    val editDialogContent: (@Composable (HyphenLinkScope) -> Unit)? = null,
    val defaultUi: Boolean = true,
) {
    internal val hasAnyHandler: Boolean
        get() = onFollow != null || onTap != null || onLongPress != null ||
            overlayContent != null || hoverContent != null || editDialogContent != null
}

/**
 * Action and layout scope passed to code block chrome slots in [CodeBlockInteractions].
 *
 * Header/footer slots are constrained to the fence line's exact height and clipped via
 * `clipToBounds()`; use [maxHeight] to size custom controls cleanly inside the line.
 */
class CodeBlockScope internal constructor(
    val span: MarkupStyleRange,
    val language: String,
    val languages: List<String>,
    val code: String,
    val rawMarkdown: String,
    val isClosed: Boolean,
    val isOpeningLineRevealed: Boolean,
    val isClosingLineRevealed: Boolean,
    val isReadOnly: Boolean,
    val enabled: Boolean,
    val maxHeight: Dp,
    val textColor: Color,
    val chipStyle: CodeChipStyle,
    val state: HyphenTextState,
    private val onCopyText: (label: String, text: String) -> Unit,
) {
    val displayLanguage: String get() = language.ifBlank { "plain" }
    val lineCount: Int get() = if (code.isEmpty()) 0 else code.count { it == '\n' } + 1

    fun setLanguage(newLanguage: String) = state.updateCodeFenceLanguage(span, newLanguage)

    fun copyCode(label: String = "Code") {
        if (code.isNotEmpty()) onCopyText(label, code)
    }

    fun delete() = state.replaceSpanText(span, "", keepStyle = false)
}

/**
 * Optional header and footer overlay slots for fenced code blocks.
 *
 * Slots are strictly constrained to the fence line height and clipped to prevent overlapping code
 * lines or prose. When `blockBackground` is enabled, `headerEnd` and `footerEnd` align flush with
 * the outer code-card corners (and receive the extra vertical card padding in `maxHeight`).
 * Leaving a slot `null` falls back to the built-in defaults (which add `4.dp` inner corner margin)
 * controlled by [com.denser.hyphen.ui.style.CodeStyles.showLanguagePicker] (`headerEnd`) and
 * [com.denser.hyphen.ui.style.CodeStyles.showCopyButton] (`footerEnd`); passing an empty lambda
 * suppresses the default without disabling fence marker hiding.
 */
@Immutable
data class CodeBlockInteractions(
    val headerStart: (@Composable (CodeBlockScope) -> Unit)? = null,
    val headerEnd: (@Composable (CodeBlockScope) -> Unit)? = null,
    val footerStart: (@Composable (CodeBlockScope) -> Unit)? = null,
    val footerEnd: (@Composable (CodeBlockScope) -> Unit)? = null,
)

@Immutable
data class HyphenInteractions(
    val links: LinkInteractions = LinkInteractions(),
    val mentions: SpanHandler<HyphenMentionScope> = SpanHandler(),
    val inlineCode: SpanHandler<HyphenInlineCodeScope> = SpanHandler(),
    val passthrough: SpanHandler<HyphenPassthroughScope> = SpanHandler(),
    val other: SpanHandler<HyphenGenericSpanScope> = SpanHandler(),
    val codeBlock: CodeBlockInteractions = CodeBlockInteractions(),
    val onEvent: ((HyphenSpanScope<MarkupStyle>) -> Boolean)? = null,
    val hoverDelayMillis: Long = 350L,
)

@DslMarker
annotation class HyphenInteractionsDsl

/** Flat `@HyphenInteractionsDsl` builder for constructing [HyphenInteractions] via `copy(...)`. */
@HyphenInteractionsDsl
class HyphenInteractionsBuilder {
    var links: LinkInteractions = LinkInteractions()
    var mentions: SpanHandler<HyphenMentionScope> = SpanHandler()
    var inlineCode: SpanHandler<HyphenInlineCodeScope> = SpanHandler()
    var passthrough: SpanHandler<HyphenPassthroughScope> = SpanHandler()
    var other: SpanHandler<HyphenGenericSpanScope> = SpanHandler()
    var codeBlock: CodeBlockInteractions = CodeBlockInteractions()
    var onEvent: ((HyphenSpanScope<MarkupStyle>) -> Boolean)? = null
    var hoverDelayMillis: Long = 350L

    internal fun build() = HyphenInteractions(
        links, mentions, inlineCode, passthrough, other, codeBlock, onEvent, hoverDelayMillis,
    )
}

fun hyphenInteractions(block: HyphenInteractionsBuilder.() -> Unit): HyphenInteractions =
    HyphenInteractionsBuilder().apply(block).build()

internal fun createSpanScope(
    span: MarkupStyleRange,
    overlappingSpans: List<MarkupStyleRange>,
    trigger: SpanTrigger,
    inputDevice: SpanInputDevice,
    isReadOnly: Boolean,
    anchor: SpanAnchor,
    state: HyphenTextState,
    onDismiss: () -> Unit,
    onOpenOverlay: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
    onFollowUrl: (String) -> Unit,
): HyphenSpanScope<MarkupStyle> {
    val displayText = state.textOf(span)
    val rawMarkdown = state.markdownOf(span)
    return when (val style = span.style) {
        is MarkupStyle.Link -> HyphenLinkScope(
            span, style, displayText, rawMarkdown, overlappingSpans, trigger, inputDevice,
            isReadOnly, anchor, state, onDismiss, onOpenOverlay, onCopyText, onFollowUrl,
        )
        is MarkupStyle.Mention -> HyphenMentionScope(
            span, style, displayText, rawMarkdown, overlappingSpans, trigger, inputDevice,
            isReadOnly, anchor, state, onDismiss, onOpenOverlay, onCopyText,
        )
        is MarkupStyle.InlineCode -> HyphenInlineCodeScope(
            span, style, displayText, rawMarkdown, overlappingSpans, trigger, inputDevice,
            isReadOnly, anchor, state, onDismiss, onOpenOverlay, onCopyText,
        )
        is MarkupStyle.Passthrough -> HyphenPassthroughScope(
            span, style, displayText, rawMarkdown, overlappingSpans, trigger, inputDevice,
            isReadOnly, anchor, state, onDismiss, onOpenOverlay, onCopyText,
        )
        else -> HyphenGenericSpanScope(
            span, style, displayText, rawMarkdown, overlappingSpans, trigger, inputDevice,
            isReadOnly, anchor, state, onDismiss, onOpenOverlay, onCopyText,
        )
    }
}

internal fun classifyPassthrough(rawMarkdown: String): PassthroughKind {
    val trimmed = rawMarkdown.trimStart()
    return when {
        trimmed.startsWith("```") || trimmed.startsWith("~~~") -> PassthroughKind.CodeFence
        trimmed.startsWith("|") -> PassthroughKind.Table
        trimmed.startsWith("[![") -> PassthroughKind.BadgeLink
        trimmed.startsWith("![") -> PassthroughKind.Image
        trimmed.startsWith("<") -> PassthroughKind.HtmlBlock
        trimmed.startsWith("[") && trimmed.contains("]:") -> PassthroughKind.ReferenceLink
        isHorizontalRule(trimmed) -> PassthroughKind.HorizontalRule
        else -> PassthroughKind.Other
    }
}

private fun isHorizontalRule(trimmed: String): Boolean {
    val line = trimmed.lineSequence().firstOrNull()?.trim().orEmpty()
    if (line.length < 3) return false
    val marker = line.firstOrNull { it == '-' || it == '*' || it == '_' } ?: return false
    var count = 0
    for (ch in line) {
        when (ch) {
            marker -> count++
            ' ', '\t' -> {}
            else -> return false
        }
    }
    return count >= 3
}
