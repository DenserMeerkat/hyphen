package com.denser.hyphen.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.LayoutDirection
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.SpanInputDevice
import com.denser.hyphen.model.SpanTrigger
import com.denser.hyphen.model.TriggerConfig
import com.denser.hyphen.state.HyphenTextState
import com.denser.hyphen.ui.interaction.HyphenGenericSpanScope
import com.denser.hyphen.ui.interaction.HyphenInlineCodeScope
import com.denser.hyphen.ui.interaction.HyphenLinkScope
import com.denser.hyphen.ui.interaction.HyphenMentionScope
import com.denser.hyphen.ui.interaction.HyphenPassthroughScope
import com.denser.hyphen.ui.interaction.PassthroughKind
import com.denser.hyphen.ui.interaction.SpanAnchor
import com.denser.hyphen.ui.interaction.classifyPassthrough
import com.denser.hyphen.ui.interaction.createSpanScope
import com.denser.hyphen.ui.interaction.hyphenInteractions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpanInteractionTest {

    @Test
    fun `state exposes textOf, markdownOf, removeSpan, replaceSpanText, editLink, and dismissLinkEdit primitives`() {
        val state = HyphenTextState("Visit [GitHub](https://github.com) and **bold**")
        val linkSpan = state.spans.first { it.style is MarkupStyle.Link }
        val boldSpan = state.spans.first { it.style == MarkupStyle.Bold }

        assertEquals("GitHub", state.textOf(linkSpan))
        assertEquals("[GitHub](https://github.com)", state.markdownOf(linkSpan))
        assertEquals("bold", state.textOf(boldSpan))
        assertEquals("**bold**", state.markdownOf(boldSpan))

        state.editLink(linkSpan)
        assertEquals(linkSpan, state.activeLinkForEditing)
        state.dismissLinkEdit()
        assertNull(state.activeLinkForEditing)

        state.editLink(linkSpan)
        assertEquals(linkSpan, state.activeLinkForEditing)

        state.removeSpan(linkSpan)
        assertNull(state.activeLinkForEditing)
        assertEquals("Visit GitHub and bold", state.text)
        assertTrue(state.spans.none { it.style is MarkupStyle.Link })

        state.undo()
        assertEquals(1, state.spans.count { it.style is MarkupStyle.Link })

        val boldAfterUndo = state.spans.first { it.style == MarkupStyle.Bold }
        state.replaceSpanText(boldAfterUndo, "strong", keepStyle = true)
        assertEquals("Visit GitHub and strong", state.text)
        assertEquals("**strong**", state.markdownOf(state.spans.first { it.style == MarkupStyle.Bold }))
    }

    @Test
    fun `openSpanInteraction and dismissSpanInteraction track lifecycle cleanly`() {
        val state = HyphenTextState("Open [Docs](https://kotlinlang.org) now")
        val linkSpan = state.spans.first { it.style is MarkupStyle.Link }
        val missingSpan = linkSpan.copy(start = 0, end = 4)

        state.openSpanInteraction(missingSpan)
        assertNull(state.activeSpanInteraction)

        state.openSpanInteraction(
            span = linkSpan,
            trigger = SpanTrigger.Tap,
            inputDevice = SpanInputDevice.Touch,
            overlappingSpans = listOf(linkSpan),
            hitOffset = linkSpan.start + 1,
        )
        val req = state.activeSpanInteraction
        assertNotNull(req)
        assertEquals(linkSpan, req.span)
        assertEquals(SpanTrigger.Tap, req.trigger)
        assertEquals(SpanInputDevice.Touch, req.inputDevice)
        assertEquals(linkSpan.start + 1, req.hitOffset)

        state.editLink(linkSpan)
        assertNull(state.activeSpanInteraction)
        assertEquals(linkSpan, state.activeLinkForEditing)

        state.openSpanInteraction(linkSpan)
        assertNotNull(state.activeSpanInteraction)
        state.removeSpan(linkSpan)
        assertNull(state.activeSpanInteraction)

        state.undo()
        val restoredLink = state.spans.first { it.style is MarkupStyle.Link }
        state.openSpanInteraction(restoredLink)
        state.replaceSpanText(restoredLink, "Reference", keepStyle = true)
        assertNull(state.activeSpanInteraction)

        val replacedLink = state.spans.first { it.style is MarkupStyle.Link }
        state.openSpanInteraction(replacedLink)
        state.undo()
        assertNull(state.activeSpanInteraction)

        val linkBeforeRedo = state.spans.first { it.style is MarkupStyle.Link }
        state.openSpanInteraction(linkBeforeRedo)
        state.redo()
        assertNull(state.activeSpanInteraction)

        val linkBeforeReload = state.spans.first { it.style is MarkupStyle.Link }
        state.openSpanInteraction(linkBeforeReload)
        state.textFieldState.edit { selection = TextRange(linkBeforeReload.start) }
        state.updateSelection(TextRange(linkBeforeReload.start))
        state.toggleLink()
        assertNull(state.activeSpanInteraction)
        assertEquals(linkBeforeReload, state.activeLinkForEditing)

        state.openSpanInteraction(linkBeforeReload)
        state.setMarkdown("Fresh content")
        assertNull(state.activeSpanInteraction)
    }

    @Test
    fun `HyphenLinkScope exposes displayText, url, inputDevice, copyUrl, follow, edit, update, and unlink`() {
        val state = HyphenTextState("Open [Docs](https://kotlinlang.org) now")
        val linkSpan = state.spans.first { it.style is MarkupStyle.Link }
        var followedUrl: String? = null
        var dismissed = false
        var overlayOpened = false
        var copied: Pair<String, String>? = null

        val scope = createSpanScope(
            span = linkSpan,
            overlappingSpans = listOf(linkSpan),
            trigger = SpanTrigger.Tap,
            inputDevice = SpanInputDevice.Touch,
            isReadOnly = false,
            anchor = SpanAnchor(
                bounds = Rect(10f, 0f, 50f, 20f),
                boundsInRoot = Rect(20f, 10f, 60f, 30f),
                boundsInWindow = Rect(30f, 40f, 70f, 60f),
                tapOffset = Offset(20f, 10f),
                layoutDirection = LayoutDirection.Ltr,
            ),
            state = state,
            onDismiss = { dismissed = true },
            onOpenOverlay = { overlayOpened = true },
            onCopyText = { label, text -> copied = label to text },
            onFollowUrl = { followedUrl = it },
        ) as HyphenLinkScope

        assertEquals("Docs", scope.displayText)
        assertEquals("https://kotlinlang.org", scope.url)
        assertEquals("[Docs](https://kotlinlang.org)", scope.rawMarkdown)
        assertEquals(TextRange(5, 9), scope.range)
        assertEquals(SpanInputDevice.Touch, scope.inputDevice)
        assertEquals(listOf(linkSpan), scope.overlappingSpans)
        assertEquals(Rect(30f, 40f, 70f, 60f), scope.anchor.boundsInWindow)

        scope.copyUrl()
        assertEquals("URL" to "https://kotlinlang.org", copied)

        scope.follow()
        assertEquals("https://kotlinlang.org", followedUrl)

        scope.openOverlay()
        assertTrue(overlayOpened)

        scope.edit()
        assertTrue(dismissed)
        assertEquals(linkSpan, state.activeLinkForEditing)

        scope.update(newText = "Kotlin Docs", newUrl = "https://kotlinlang.org/docs")
        assertEquals("Open Kotlin Docs now", state.text)
        assertEquals("Open [Kotlin Docs](https://kotlinlang.org/docs) now", state.toMarkdown())

        val updatedLink = state.spans.first { it.style is MarkupStyle.Link }
        val updatedScope = createSpanScope(
            span = updatedLink,
            overlappingSpans = listOf(updatedLink),
            trigger = SpanTrigger.LongPress,
            inputDevice = SpanInputDevice.Mouse,
            isReadOnly = false,
            anchor = scope.anchor,
            state = state,
            onDismiss = {},
            onOpenOverlay = {},
            onCopyText = { _, _ -> },
            onFollowUrl = {},
        ) as HyphenLinkScope
        updatedScope.unlink()
        assertEquals("Open Kotlin Docs now", state.text)
        assertTrue(state.spans.none { it.style is MarkupStyle.Link })
    }

    @Test
    fun `HyphenMentionScope exposes metadata, copyId, replaceMention, and delete actions`() {
        val state = HyphenTextState(
            "Hi [@Alice](user:alice-1)!",
            listOf(TriggerConfig("@", "user")),
        )
        val mentionSpan = state.spans.first { it.style is MarkupStyle.Mention }
        var copied: Pair<String, String>? = null

        val scope = createSpanScope(
            span = mentionSpan,
            overlappingSpans = listOf(mentionSpan),
            trigger = SpanTrigger.Tap,
            inputDevice = SpanInputDevice.Mouse,
            isReadOnly = false,
            anchor = SpanAnchor.empty(),
            state = state,
            onDismiss = {},
            onOpenOverlay = {},
            onCopyText = { label, text -> copied = label to text },
            onFollowUrl = {},
        ) as HyphenMentionScope

        assertEquals("@Alice", scope.displayText)
        assertEquals("alice-1", scope.id)
        assertEquals("user", scope.scheme)
        assertEquals("[@Alice](user:alice-1)", scope.rawMarkdown)

        scope.copyId()
        assertEquals("Mention ID" to "alice-1", copied)

        scope.replaceMention("@Bob", newScheme = "user", newId = "bob-2")
        assertEquals("Hi @Bob!", state.text)
        assertEquals("Hi [@Bob](user:bob-2)!", state.toMarkdown())

        val nextMention = state.spans.first { it.style is MarkupStyle.Mention }
        (createSpanScope(
            span = nextMention,
            overlappingSpans = listOf(nextMention),
            trigger = SpanTrigger.SecondaryClick,
            inputDevice = SpanInputDevice.Mouse,
            isReadOnly = false,
            anchor = SpanAnchor.empty(),
            state = state,
            onDismiss = {},
            onOpenOverlay = {},
            onCopyText = { _, _ -> },
            onFollowUrl = {},
        ) as HyphenMentionScope).delete()

        assertEquals("Hi !", state.text)
        assertTrue(state.spans.none { it.style is MarkupStyle.Mention })
    }

    @Test
    fun `HyphenInlineCodeScope exposes code and copyCode and removeStyle`() {
        val state = HyphenTextState("Run `println()`")
        val codeSpan = state.spans.first { it.style == MarkupStyle.InlineCode }
        var copied: Pair<String, String>? = null

        val scope = createSpanScope(
            span = codeSpan,
            overlappingSpans = listOf(codeSpan),
            trigger = SpanTrigger.LongPress,
            inputDevice = SpanInputDevice.Touch,
            isReadOnly = false,
            anchor = SpanAnchor.empty(),
            state = state,
            onDismiss = {},
            onOpenOverlay = {},
            onCopyText = { label, text -> copied = label to text },
            onFollowUrl = {},
        ) as HyphenInlineCodeScope

        assertEquals("println()", scope.code)
        assertEquals("`println()`", scope.rawMarkdown)

        scope.copyCode()
        assertEquals("Code" to "println()", copied)

        scope.removeStyle()
        assertEquals("Run println()", state.text)
        assertTrue(state.spans.isEmpty())
    }

    @Test
    fun `HyphenPassthroughScope classifies markdown kinds and supports copyRaw`() {
        assertEquals(PassthroughKind.CodeFence, classifyPassthrough("```kotlin\nval x = 1\n```"))
        assertEquals(PassthroughKind.CodeFence, classifyPassthrough("~~~\ntext\n~~~"))
        assertEquals(PassthroughKind.Table, classifyPassthrough("| a | b |\n| - | - |"))
        assertEquals(PassthroughKind.BadgeLink, classifyPassthrough("[![ci](a.svg)](https://example.com)"))
        assertEquals(PassthroughKind.Image, classifyPassthrough("![alt](img.png)"))
        assertEquals(PassthroughKind.HorizontalRule, classifyPassthrough("---"))
        assertEquals(PassthroughKind.HorizontalRule, classifyPassthrough("* * *"))
        assertEquals(PassthroughKind.HtmlBlock, classifyPassthrough("<div>hi</div>"))
        assertEquals(PassthroughKind.ReferenceLink, classifyPassthrough("[ref]: https://example.com"))
        assertEquals(PassthroughKind.Other, classifyPassthrough("something else"))

        val state = HyphenTextState("![Logo](https://example.com/logo.png)")
        val passthroughSpan = state.spans.first { it.style is MarkupStyle.Passthrough }
        var copied: Pair<String, String>? = null
        val scope = createSpanScope(
            span = passthroughSpan,
            overlappingSpans = listOf(passthroughSpan),
            trigger = SpanTrigger.Tap,
            inputDevice = SpanInputDevice.Mouse,
            isReadOnly = true,
            anchor = SpanAnchor.empty(),
            state = state,
            onDismiss = {},
            onOpenOverlay = {},
            onCopyText = { label, text -> copied = label to text },
            onFollowUrl = {},
        ) as HyphenPassthroughScope

        assertEquals(PassthroughKind.Image, scope.kind)
        scope.copyRaw()
        assertEquals("Markdown" to "![Logo](https://example.com/logo.png)", copied)
    }

    @Test
    fun `HyphenGenericSpanScope and overlappingSpans work on general spans`() {
        val state = HyphenTextState("**_combo_**")
        val boldSpan = state.spans.first { it.style == MarkupStyle.Bold }
        val italicSpan = state.spans.first { it.style == MarkupStyle.Italic }

        val scope = createSpanScope(
            span = boldSpan,
            overlappingSpans = listOf(boldSpan, italicSpan),
            trigger = SpanTrigger.Hover,
            inputDevice = SpanInputDevice.Mouse,
            isReadOnly = false,
            anchor = SpanAnchor.empty(),
            state = state,
            onDismiss = {},
            onOpenOverlay = {},
            onCopyText = { _, _ -> },
            onFollowUrl = {},
        ) as HyphenGenericSpanScope

        assertEquals(listOf(boldSpan, italicSpan), scope.overlappingSpans)
        assertEquals("combo", scope.displayText)

        scope.removeStyle()
        assertEquals("combo", state.text)
        assertTrue(state.spans.any { it.style == MarkupStyle.Italic })
        assertTrue(state.spans.none { it.style == MarkupStyle.Bold })
    }

    @Test
    fun `hyphenInteractions DSL builds expected configuration`() {
        val config = hyphenInteractions {
            hoverDelayMillis = 200L
            links {
                defaultUi = false
                onTap = { true }
                onFollow = {}
            }
            mentions {
                onLongPress = { true }
            }
            inlineCode {
                onLongPress = { it.copyCode(); true }
            }
            passthrough {
                onTap = { it.kind == PassthroughKind.Image }
            }
            other {
                onTap = { false }
            }
            onEvent = { false }
        }

        assertEquals(200L, config.hoverDelayMillis)
        assertFalse(config.links.defaultUi)
        assertTrue(config.links.hasAnyHandler)
        assertTrue(config.mentions.hasAnyHandler)
        assertTrue(config.inlineCode.hasAnyHandler)
        assertTrue(config.passthrough.hasAnyHandler)
        assertTrue(config.other.hasAnyHandler)
        assertNotNull(config.onEvent)
    }
}
