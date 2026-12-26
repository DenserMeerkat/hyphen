package com.denser.hyphen.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.denser.hyphen.markdown.CodeFenceUtils
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.state.BlockStyleManager
import com.denser.hyphen.state.HyphenTextState
import com.denser.hyphen.ui.code.toCodeHighlights
import com.denser.hyphen.ui.interaction.CodeBlockScope
import com.denser.hyphen.ui.interaction.hyphenInteractions
import com.denser.hyphen.ui.internal.VisualTransform
import com.denser.hyphen.ui.internal.endSlotMaxWidth
import com.denser.hyphen.ui.internal.processMarkdownInput
import com.denser.hyphen.ui.style.CodeChipStyle
import com.denser.hyphen.ui.style.DividerLineStyle
import com.denser.hyphen.ui.style.HyphenStyleConfig
import com.denser.hyphen.ui.style.PillStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VisualOverhaulTest {

    @Test
    fun `style config presets and DSL produce expected themed defaults and overrides`() {
        val light = HyphenStyleConfig.light()
        val dark = HyphenStyleConfig.dark()

        assertNotEquals(light.headings.h1.color, dark.headings.h1.color)
        assertNotEquals(light.link.color, dark.link.color)
        assertNotNull(light.code.inlinePill)
        assertNotNull(light.inline.highlightPill)
        assertNull(light.mentions.defaultPill)
        assertEquals(Color.Gray.copy(alpha = 0.08f), light.blockquote.backgroundColor)
        assertEquals(Color.Gray.copy(alpha = 0.4f), light.blockquote.barColor)
        assertTrue(light.code.showCopyButton)
        assertEquals('•', light.lists.bullet.marker)

        val custom = HyphenStyleConfig.dark {
            code = code.copy(
                showLanguagePicker = false,
                inlinePill = PillStyle(backgroundColor = Color.Red),
            )
            mentions = mentions.copy(defaultPill = PillStyle(backgroundColor = Color.Blue))
            indentSpaces = 4
            divider = divider.copy(
                color = Color.Green,
                lineStyle = DividerLineStyle.Dashed,
                horizontalInset = 12.dp,
            )
        }

        assertFalse(custom.code.showLanguagePicker)
        assertEquals(Color.Red, custom.code.inlinePill?.backgroundColor)
        assertEquals(Color.Blue, custom.mentions.defaultPill?.backgroundColor)
        assertEquals(4, custom.indentSpaces)
        assertEquals(Color.Green, custom.divider.color)
        assertEquals(DividerLineStyle.Dashed, custom.divider.lineStyle)
        assertEquals(12.dp, custom.divider.horizontalInset)
    }

    @Test
    fun `CodeFenceUtils parses and replaces languages for backticks, tildes, indentation, and extra info`() {
        val basic = CodeFenceUtils.parseOpening("```kotlin\nval x = 1\n```")
        assertNotNull(basic)
        assertEquals("kotlin", basic.language)
        assertEquals('`', basic.markerChar)
        assertEquals(3, basic.markerLength)
        assertEquals("```python\nval x = 1\n```", CodeFenceUtils.replaceLanguage("```kotlin\nval x = 1\n```", "python"))
        assertEquals("```\nval x = 1\n```", CodeFenceUtils.replaceLanguage("```kotlin\nval x = 1\n```", "plain"))

        val quad = "  ````markdown title=\"doc\"\n# hi\n  ````"
        val quadInfo = CodeFenceUtils.parseOpening(quad)
        assertNotNull(quadInfo)
        assertEquals("  ", quadInfo.indent)
        assertEquals(4, quadInfo.markerLength)
        assertEquals("markdown", quadInfo.language)
        assertEquals("  ````kotlin\n# hi\n  ````", CodeFenceUtils.replaceLanguage(quad, "kotlin"))

        val tilde = CodeFenceUtils.parseOpening("~~~py\nprint(1)\n~~~")
        assertNotNull(tilde)
        assertEquals('~', tilde.markerChar)
        assertEquals("~~~rust\nprint(1)\n~~~", CodeFenceUtils.replaceLanguage("~~~py\nprint(1)\n~~~", "rust"))

        assertNull(CodeFenceUtils.parseOpening("```inline```"))
        assertNull(CodeFenceUtils.parseOpening("text `kotlin"))
        assertTrue(CodeFenceUtils.isPlainTextLanguage(""))
        assertTrue(CodeFenceUtils.isPlainTextLanguage("plain"))
        assertTrue(CodeFenceUtils.isPlainTextLanguage("text"))
        assertTrue(CodeFenceUtils.isPlainTextLanguage("txt"))
        assertTrue(CodeFenceUtils.isPlainTextLanguage("PLAINTEXT"))
        assertTrue(CodeFenceUtils.isPlainTextLanguage("none"))
        assertFalse(CodeFenceUtils.isPlainTextLanguage("kotlin"))
        assertFalse(CodeFenceUtils.isPlainTextLanguage("json"))
    }

    @Test
    fun `updateCodeFenceLanguage updates rawMarkdown, shifts spans, and supports undo redo`() {
        val doc = "```kotlin\nval x = 1\n```\nAfter **bold**"
        val state = HyphenTextState(doc)
        val fence = state.spans.first { it.style is MarkupStyle.Passthrough }

        state.updateCodeFenceLanguage(fence, "python")
        assertEquals("```python\nval x = 1\n```\nAfter bold", state.text)
        assertEquals("```python\nval x = 1\n```\nAfter **bold**", state.toMarkdown())

        val updatedFence = state.spans.first { it.style is MarkupStyle.Passthrough }
        state.updateCodeFenceLanguage(updatedFence, "plain")
        assertEquals("```\nval x = 1\n```\nAfter **bold**", state.toMarkdown())

        state.undo()
        assertEquals("```python\nval x = 1\n```\nAfter **bold**", state.toMarkdown())
        state.undo()
        assertEquals(doc, state.toMarkdown())
        state.redo()
        assertEquals("```python\nval x = 1\n```\nAfter **bold**", state.toMarkdown())
    }

    @Test
    fun `handleSmartEnter auto-closes code fences and places cursor inside`() {
        val state = HyphenTextState("```kotlin")
        val bufferState = TextFieldState("```kotlin")
        var handled = false
        bufferState.edit {
            selection = TextRange(length)
            handled = BlockStyleManager.handleSmartEnter(state, this)
            if (handled) state.processInput(this)
        }
        assertTrue(handled)
        assertEquals("```kotlin\n\n```", bufferState.text.toString())
        assertEquals(10, bufferState.selection.start)
        assertTrue(state.spans.any { it.style is MarkupStyle.Passthrough })

        val tildeState = HyphenTextState("~~~py")
        val tildeBuf = TextFieldState("~~~py")
        var tildeHandled = false
        tildeBuf.edit {
            selection = TextRange(length)
            tildeHandled = BlockStyleManager.handleSmartEnter(tildeState, this)
        }
        assertTrue(tildeHandled)
        assertEquals("~~~py\n\n~~~", tildeBuf.text.toString())
        assertEquals(6, tildeBuf.selection.start)

        // Closing line of an existing fence must NOT auto-close again
        val existingFence = HyphenTextState("```kotlin\nval x = 1\n```")
        val existingBuf = TextFieldState("```kotlin\nval x = 1\n```")
        var existingHandled = false
        existingBuf.edit {
            selection = TextRange(length)
            existingHandled = BlockStyleManager.handleSmartEnter(existingFence, this)
        }
        assertFalse(existingHandled)

        // Inline triple backticks must NOT auto-close
        val inlineTicks = HyphenTextState("```foo```")
        val inlineBuf = TextFieldState("```foo```")
        var inlineHandled = false
        inlineBuf.edit {
            selection = TextRange(length)
            inlineHandled = BlockStyleManager.handleSmartEnter(inlineTicks, this)
        }
        assertFalse(inlineHandled)
    }

    @Test
    fun `CodeFenceUtils hide, reveal boundaries, and extractBody handle closed, unclosed, and empty fences`() {
        val raw = "```kotlin\nval x = 1\nval y = 2\n```"
        val info = CodeFenceUtils.parseOpening(raw)
        assertNotNull(info)

        assertTrue(CodeFenceUtils.shouldHideFence(info, showLanguagePicker = true, isSingleLine = false))
        assertFalse(CodeFenceUtils.shouldHideFence(info, showLanguagePicker = false, isSingleLine = false))
        assertFalse(CodeFenceUtils.shouldHideFence(info, showLanguagePicker = true, isSingleLine = true))

        val start = 5
        val end = start + raw.length
        val openEnd = start + info.openingLineEnd
        val closeStart = start + info.closingLineStart!!

        assertTrue(CodeFenceUtils.isOpeningLineTouched(start, info, openEnd, openEnd))
        assertFalse(CodeFenceUtils.isOpeningLineTouched(start, info, openEnd + 1, openEnd + 1))
        assertTrue(CodeFenceUtils.isOpeningLineTouched(start, info, openEnd - 2, openEnd + 5))

        assertFalse(CodeFenceUtils.isClosingLineTouched(start, end, info, closeStart - 1, closeStart - 1))
        assertTrue(CodeFenceUtils.isClosingLineTouched(start, end, info, closeStart, closeStart))
        assertTrue(CodeFenceUtils.isClosingLineTouched(start, end, info, end, end))
        assertFalse(CodeFenceUtils.isClosingLineTouched(start, end, info, end + 1, end + 1))

        assertEquals("val x = 1\nval y = 2", CodeFenceUtils.extractBody(raw, info))

        val singleBody = "```py\nprint(1)\n```"
        assertEquals("print(1)", CodeFenceUtils.extractBody(singleBody, CodeFenceUtils.parseOpening(singleBody)!!))

        val emptyBlankLine = "```kotlin\n\n```"
        assertEquals("", CodeFenceUtils.extractBody(emptyBlankLine, CodeFenceUtils.parseOpening(emptyBlankLine)!!))

        val emptyAdjacent = "```kotlin\n```"
        assertEquals("", CodeFenceUtils.extractBody(emptyAdjacent, CodeFenceUtils.parseOpening(emptyAdjacent)!!))

        val unclosed = "```kotlin\nval x = 1"
        val unclosedInfo = CodeFenceUtils.parseOpening(unclosed)!!
        assertFalse(CodeFenceUtils.shouldHideFence(unclosedInfo, showLanguagePicker = true, isSingleLine = false))
        assertFalse(CodeFenceUtils.isClosingLineTouched(0, unclosed.length, unclosedInfo, 0, unclosed.length))
        assertEquals("val x = 1", CodeFenceUtils.extractBody(unclosed, unclosedInfo))
    }

    @Test
    fun `updateCodeFenceLanguage preserves cursor position when cursor is inside code body`() {
        val doc = "```kotlin\nval x = 1\n```"
        val state = HyphenTextState(doc)
        val bodyCursor = doc.indexOf("val")
        state.textFieldState.edit { selection = TextRange(bodyCursor) }
        val fence = state.spans.first { it.style is MarkupStyle.Passthrough }

        state.updateCodeFenceLanguage(fence, "ts")
        assertEquals("```ts\nval x = 1\n```", state.text)
        assertEquals(TextRange(state.text.indexOf("val")), state.selection)
    }

    @Test
    fun `processMarkdownInput guards Backspace at start of non-empty code fence body`() {
        val doc = "```kotlin\nval x = 1\n```"
        val state = HyphenTextState(doc)
        val bodyStart = doc.indexOf("val")
        state.textFieldState.edit { selection = TextRange(bodyStart) }
        state.updateSelection(state.selection)

        state.textFieldState.edit {
            replace(bodyStart - 1, bodyStart, "")
            processMarkdownInput(state, this)
        }
        assertEquals(doc, state.text)

        // Multi-character selection deletion across the opening newline is allowed
        state.textFieldState.edit { selection = TextRange(bodyStart - 2, bodyStart + 1) }
        state.updateSelection(state.selection)
        state.textFieldState.edit {
            replace(bodyStart - 2, bodyStart + 1, "")
            processMarkdownInput(state, this)
        }
        assertNotEquals(doc, state.text)

        // Empty closed fence is not trapped
        val emptyDoc = "```kotlin\n\n```"
        val emptyState = HyphenTextState(emptyDoc)
        val emptyBodyStart = emptyDoc.indexOf("\n\n") + 1
        emptyState.textFieldState.edit { selection = TextRange(emptyBodyStart) }
        emptyState.updateSelection(emptyState.selection)
        emptyState.textFieldState.edit {
            replace(emptyBodyStart - 1, emptyBodyStart, "")
            processMarkdownInput(emptyState, this)
        }
        assertEquals("```kotlin\n```", emptyState.text)
    }

    @Test
    fun `extractBodyRange, computeSlotBudget, CodeBlockScope, and AnnotatedString highlights work cleanly`() {
        val raw = "```kotlin\nval a = 1\nval b = 2\n```"
        val info = CodeFenceUtils.parseOpening(raw)!!
        val range = CodeFenceUtils.extractBodyRange(raw, info)
        assertEquals("val a = 1\nval b = 2", raw.substring(range.first, range.last + 1))

        val empty = "```kotlin\n\n```"
        assertTrue(CodeFenceUtils.extractBodyRange(empty, CodeFenceUtils.parseOpening(empty)!!).isEmpty())

        assertEquals(232, endSlotMaxWidth(layoutWidth = 300, reservedWidthPx = 60, gapPx = 8))
        assertEquals(300, endSlotMaxWidth(layoutWidth = 300, reservedWidthPx = 0, gapPx = 8))
        assertEquals(202, endSlotMaxWidth(layoutWidth = 300, reservedWidthPx = 90, gapPx = 8))
        assertEquals(0, endSlotMaxWidth(layoutWidth = 50, reservedWidthPx = 90, gapPx = 8))
        assertEquals(0, endSlotMaxWidth(layoutWidth = 0, reservedWidthPx = 0, gapPx = 8))

        var copied = ""
        val state = HyphenTextState(raw)
        val fence = state.spans.first { it.style is MarkupStyle.Passthrough }
        val scope = CodeBlockScope(
            span = fence,
            language = "",
            languages = listOf("plain", "kotlin"),
            code = "val a = 1\nval b = 2",
            rawMarkdown = raw,
            isClosed = true,
            isOpeningLineRevealed = false,
            isClosingLineRevealed = false,
            isReadOnly = false,
            enabled = true,
            maxHeight = 20.dp,
            textColor = Color.Gray,
            chipStyle = CodeChipStyle(),
            state = state,
            onCopyText = { _, text -> copied = text },
        )
        assertEquals("plain", scope.displayLanguage)
        assertEquals(2, scope.lineCount)
        scope.copyCode()
        assertEquals("val a = 1\nval b = 2", copied)

        val emptyScope = CodeBlockScope(
            span = fence, language = "kotlin", languages = emptyList(), code = "", rawMarkdown = empty,
            isClosed = true, isOpeningLineRevealed = false, isClosingLineRevealed = false,
            isReadOnly = false, enabled = true, maxHeight = 20.dp, textColor = Color.Gray,
            chipStyle = CodeChipStyle(), state = state, onCopyText = { _, text -> copied = text },
        )
        copied = "unchanged"
        assertEquals(0, emptyScope.lineCount)
        emptyScope.copyCode()
        assertEquals("unchanged", copied)

        val interactions = hyphenInteractions {
            codeBlock = codeBlock.copy(
                headerStart = {},
                footerStart = {},
            )
        }
        assertNotNull(interactions.codeBlock.headerStart)
        assertNotNull(interactions.codeBlock.footerStart)
        assertNull(interactions.codeBlock.headerEnd)
        assertNull(interactions.codeBlock.footerEnd)

        val annotated = buildAnnotatedString {
            withStyle(SpanStyle(color = Color.Red)) { append("val") }
            append(" x = 1")
        }
        val highlights = annotated.toCodeHighlights()
        assertEquals(1, highlights.size)
        assertEquals(0, highlights[0].start)
        assertEquals(3, highlights[0].end)
        assertEquals(Color.Red, highlights[0].style.color)

        assertEquals(Color.Unspecified, HyphenStyleConfig.light().code.chipStyle.backgroundColor)
        assertNull(HyphenStyleConfig.light().code.highlighter)
    }

    @Test
    fun `bulletMarker swaps dash and star 1-to-1 including indented items and ignores dot and checkboxes`() {
        val state = HyphenTextState("- one\n  * two\n• three\n- [ ] task")
        val edits = VisualTransform.buildEdits(state.text, state.spans, bulletMarker = '•')
        val bulletEdits = edits.filter { it.replacement == "•" }

        assertEquals(2, bulletEdits.size)
        assertEquals(0..1, bulletEdits[0].start..bulletEdits[0].end)
        assertEquals(8..9, bulletEdits[1].start..bulletEdits[1].end)

        val index = VisualTransform.VisualOffsetIndex(edits)
        for (offset in 0..state.text.indexOf("- [ ]")) {
            assertEquals(offset, index.toVisual(offset), "Offset drift at $offset")
        }
        assertEquals("• one\n  • two\n• three\n  task", VisualTransform.plainCopiedText(state.text, state.spans, 0, state.text.length, bulletMarker = '•'))
    }
}
