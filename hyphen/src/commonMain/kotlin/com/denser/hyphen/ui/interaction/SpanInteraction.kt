package com.denser.hyphen.ui.interaction

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.LayoutDirection
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.SpanInputDevice
import com.denser.hyphen.model.SpanTrigger
import com.denser.hyphen.state.HyphenTextState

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

@Immutable
data class HyphenInteractions(
    val links: LinkInteractions = LinkInteractions(),
    val mentions: SpanHandler<HyphenMentionScope> = SpanHandler(),
    val inlineCode: SpanHandler<HyphenInlineCodeScope> = SpanHandler(),
    val passthrough: SpanHandler<HyphenPassthroughScope> = SpanHandler(),
    val other: SpanHandler<HyphenGenericSpanScope> = SpanHandler(),
    val onEvent: ((HyphenSpanScope<MarkupStyle>) -> Boolean)? = null,
    val hoverDelayMillis: Long = 350L,
)

@DslMarker
annotation class HyphenInteractionsDsl

@HyphenInteractionsDsl
class SpanHandlerBuilder<T : HyphenSpanScope<*>> {
    var onTap: ((T) -> Boolean)? = null
    var onLongPress: ((T) -> Boolean)? = null
    var overlayContent: (@Composable (T) -> Unit)? = null
    var hoverContent: (@Composable (T) -> Unit)? = null

    internal fun build() = SpanHandler(onTap, onLongPress, overlayContent, hoverContent)
}

@HyphenInteractionsDsl
class LinkInteractionsBuilder {
    var onFollow: ((url: String) -> Unit)? = null
    var onTap: ((HyphenLinkScope) -> Boolean)? = null
    var onLongPress: ((HyphenLinkScope) -> Boolean)? = null
    var overlayContent: (@Composable (HyphenLinkScope) -> Unit)? = null
    var hoverContent: (@Composable (HyphenLinkScope) -> Unit)? = null
    var editDialogContent: (@Composable (HyphenLinkScope) -> Unit)? = null
    var defaultUi: Boolean = true

    internal fun build() = LinkInteractions(
        onFollow, onTap, onLongPress, overlayContent, hoverContent, editDialogContent, defaultUi,
    )
}

@HyphenInteractionsDsl
class HyphenInteractionsBuilder {
    private var linksConfig = LinkInteractions()
    private var mentionsConfig = SpanHandler<HyphenMentionScope>()
    private var inlineCodeConfig = SpanHandler<HyphenInlineCodeScope>()
    private var passthroughConfig = SpanHandler<HyphenPassthroughScope>()
    private var otherConfig = SpanHandler<HyphenGenericSpanScope>()

    var onEvent: ((HyphenSpanScope<MarkupStyle>) -> Boolean)? = null
    var hoverDelayMillis: Long = 350L

    fun links(block: LinkInteractionsBuilder.() -> Unit) {
        linksConfig = LinkInteractionsBuilder().apply(block).build()
    }

    fun mentions(block: SpanHandlerBuilder<HyphenMentionScope>.() -> Unit) {
        mentionsConfig = SpanHandlerBuilder<HyphenMentionScope>().apply(block).build()
    }

    fun inlineCode(block: SpanHandlerBuilder<HyphenInlineCodeScope>.() -> Unit) {
        inlineCodeConfig = SpanHandlerBuilder<HyphenInlineCodeScope>().apply(block).build()
    }

    fun passthrough(block: SpanHandlerBuilder<HyphenPassthroughScope>.() -> Unit) {
        passthroughConfig = SpanHandlerBuilder<HyphenPassthroughScope>().apply(block).build()
    }

    fun other(block: SpanHandlerBuilder<HyphenGenericSpanScope>.() -> Unit) {
        otherConfig = SpanHandlerBuilder<HyphenGenericSpanScope>().apply(block).build()
    }

    internal fun build() = HyphenInteractions(
        links = linksConfig,
        mentions = mentionsConfig,
        inlineCode = inlineCodeConfig,
        passthrough = passthroughConfig,
        other = otherConfig,
        onEvent = onEvent,
        hoverDelayMillis = hoverDelayMillis,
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
