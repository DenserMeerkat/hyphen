package com.denser.hyphen.ui.internal

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.TextRange
import com.denser.hyphen.state.HyphenTextState
import com.denser.hyphen.ui.internal.processMarkdownInput
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.TriggerConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNotNull

class EditorExtensionsTest {

    @Test
    fun testProcessMarkdownInput_softEnterDetectsNewline() {
        val state = HyphenTextState(initialText = "- Item 1")
        state.textFieldState.setTextAndPlaceCursorAtEnd("- Item 1")

        val bufferState = TextFieldState("- Item 1")

        bufferState.edit {
            insert(length, "\n")
            processMarkdownInput(state = state, buffer = this)
        }

        val resultingText = bufferState.text.toString()
        assertTrue(
            resultingText.contains("- Item 1\n-\u00A0"),
            "Expected SmartEnter to intercept the newline and insert a new bullet point, but got: $resultingText"
        )
    }

    @Test
    fun testProcessMarkdownInput_softEnterDetectsNewline_withMobileMultiChanges() {
        val state = HyphenTextState(initialText = "- Item 1")
        state.textFieldState.setTextAndPlaceCursorAtEnd("- Item 1")

        val bufferState = TextFieldState("- Item 1")

        bufferState.edit {
            replace(2, 6, "Item")
            insert(length, "\n")
            processMarkdownInput(state = state, buffer = this)
        }

        val resultingText = bufferState.text.toString()
        assertTrue(
            resultingText.contains("- Item 1\n-\u00A0"),
            "Expected SmartEnter to intercept the newline and insert a new bullet point, but got: $resultingText"
        )
    }

    @Test
    fun testProcessMarkdownInput_softEnterOnUncheckedCheckbox_insertsNewUncheckedCheckbox() {
        val text = "- [ ] Task 1"
        val state = HyphenTextState(initialText = text)
        state.textFieldState.setTextAndPlaceCursorAtEnd(text)

        val bufferState = TextFieldState(text)

        bufferState.edit {
            insert(length, "\n")
            processMarkdownInput(state = state, buffer = this)
        }

        val resultingText = bufferState.text.toString()
        assertEquals(
            "- [ ] Task 1\n- [ ]\u00A0",
            resultingText,
            "Expected SmartEnter to append a new unchecked checkbox."
        )
    }

    @Test
    fun testProcessMarkdownInput_softEnterOnCheckedCheckbox_insertsNewUncheckedCheckbox() {
        val text = "- [x] Done task"
        val state = HyphenTextState(initialText = text)
        state.textFieldState.setTextAndPlaceCursorAtEnd(text)

        val bufferState = TextFieldState(text)

        bufferState.edit {
            insert(length, "\n")
            processMarkdownInput(state = state, buffer = this)
        }

        val resultingText = bufferState.text.toString()
        assertEquals(
            "- [x] Done task\n- [ ]\u00A0",
            resultingText,
            "Expected SmartEnter on a checked task to append a new UNCHECKED checkbox."
        )
    }

    @Test
    fun testProcessMarkdownInput_softEnterOnEmptyCheckbox_removesCheckboxPrefix() {
        // Simulating the user hitting enter on a line that only contains a checkbox
        val text = "- [ ] "
        val state = HyphenTextState(initialText = text)
        state.textFieldState.setTextAndPlaceCursorAtEnd(text)

        val bufferState = TextFieldState(text)

        bufferState.edit {
            insert(length, "\n")
            processMarkdownInput(state = state, buffer = this)
        }

        val resultingText = bufferState.text.toString()
        assertEquals(
            "",
            resultingText,
            "Expected SmartEnter on an empty checkbox to remove the prefix and exit the list."
        )
    }

    @Test
    fun testProcessMarkdownInput_softEnterOnOrderedList_incrementsNumber() {
        val text = "1. First step"
        val state = HyphenTextState(initialText = text)
        state.textFieldState.setTextAndPlaceCursorAtEnd(text)

        val bufferState = TextFieldState(text)

        bufferState.edit {
            insert(length, "\n")
            processMarkdownInput(state = state, buffer = this)
        }

        val resultingText = bufferState.text.toString()
        assertEquals(
            "1. First step\n2.\u00A0",
            resultingText,
            "Expected SmartEnter to increment the ordered list number to 2."
        )
    }

    @Test
    fun testProcessMarkdownInput_softEnterOnEmptyBulletList_removesPrefix() {
        val text = "- "
        val state = HyphenTextState(initialText = text)
        state.textFieldState.setTextAndPlaceCursorAtEnd(text)

        val bufferState = TextFieldState(text)

        bufferState.edit {
            insert(length, "\n")
            processMarkdownInput(state = state, buffer = this)
        }

        val resultingText = bufferState.text.toString()
        assertEquals(
            "",
            resultingText,
            "Expected SmartEnter on an empty bullet item to exit the list."
        )
    }

    @Test
    fun testProcessMarkdownInput_softEnterOnBlockquote_appendsNewBlockquotePrefix() {
        val text = "> Quote"
        val state = HyphenTextState(initialText = text)
        state.textFieldState.setTextAndPlaceCursorAtEnd(text)

        val bufferState = TextFieldState(text)

        bufferState.edit {
            insert(length, "\n")
            processMarkdownInput(state = state, buffer = this)
        }

        val resultingText = bufferState.text.toString()
        assertEquals(
            "> Quote\n>\u00A0",
            resultingText,
            "Expected SmartEnter to append a new blockquote prefix."
        )
    }

    @Test
    fun testProcessMarkdownInput_softEnterOnEmptyBlockquote_removesBlockquotePrefix() {
        val text = "> "
        val state = HyphenTextState(initialText = text)
        state.textFieldState.setTextAndPlaceCursorAtEnd(text)

        val bufferState = TextFieldState(text)

        bufferState.edit {
            insert(length, "\n")
            processMarkdownInput(state = state, buffer = this)
        }

        val resultingText = bufferState.text.toString()
        assertEquals(
            "",
            resultingText,
            "Expected SmartEnter on an empty blockquote to remove prefix."
        )
    }

    @Test
    fun testProcessMarkdownInput_backspaceOnEmptyBlockquotePrefix_clearsEntirePrefix() {
        val text = "> "
        val state = HyphenTextState(initialText = text)
        state.textFieldState.setTextAndPlaceCursorAtEnd(text) // cursor at index 2

        val bufferState = TextFieldState(">") // simulate deleting the space

        bufferState.edit {
            processMarkdownInput(state = state, buffer = this)
        }

        val resultingText = bufferState.text.toString()
        assertEquals(
            "",
            resultingText,
            "Expected Backspace on empty blockquote prefix to clear the rest of the prefix."
        )
    }

    @Test
    fun testProcessMarkdownInput_backspaceOnEmptyCheckboxPrefix_clearsEntirePrefix() {
        val text = "- [ ] "
        val state = HyphenTextState(initialText = text)
        state.textFieldState.setTextAndPlaceCursorAtEnd(text) // cursor at index 6

        val bufferState = TextFieldState("- [ ]") // simulate deleting the trailing space

        bufferState.edit {
            processMarkdownInput(state = state, buffer = this)
        }

        val resultingText = bufferState.text.toString()
        assertEquals(
            "",
            resultingText,
            "Expected Backspace on empty checkbox prefix to clear the rest of the prefix."
        )
    }

    @Test
    fun testProcessMarkdownInput_pasteBlockquote() {
        val state = HyphenTextState(initialText = "")
        val bufferState = TextFieldState("> asdaasdda")

        bufferState.edit {
            processMarkdownInput(state = state, buffer = this)
        }

        // Verify that the span is added
        val blockquoteSpan = state.spans.find { it.style is MarkupStyle.Blockquote }
        assertNotNull(blockquoteSpan, "Expected Blockquote span to be created upon pasting.")
        assertEquals(0, blockquoteSpan.start)
        assertEquals(11, blockquoteSpan.end)
    }

    @Test
    fun testProcessMarkdownInput_backspaceOnEmptyBlockquoteLineStart_deletesPrefix() {
        val initialText = "Hello\n> "
        val state = HyphenTextState(initialText = initialText)
        state.setMarkdown(initialText)
        state.textFieldState.edit {
            this.selection = TextRange(6) // cursor is at start of line 2 prefix
        }

        // Simulate deleting the newline before '> ' (which happens when cursor is visually at start of line 2)
        val bufferState = TextFieldState("Hello> ") // deleted '\n' at index 5

        bufferState.edit {
            processMarkdownInput(state = state, buffer = this)
        }

        // Verify that prefix is deleted and newline is restored
        assertEquals("Hello\n", bufferState.text.toString(), "Expected blockquote prefix to be deleted and newline restored.")
    }

    @Test
    fun testProcessMarkdownInput_softEnterOnHeading_doesNotCarryOverHeadingStyle() {
        val state = HyphenTextState("# Header")
        state.textFieldState.setTextAndPlaceCursorAtEnd("# Header")

        val bufferState = TextFieldState("# Header")

        bufferState.edit {
            insert(length, "\n")
            processMarkdownInput(state = state, buffer = this)
        }

        // The heading style H1 should only cover "# Header" (the first line), not the second line.
        val headingSpans = state.spans.filter { it.style is MarkupStyle.H1 }
        assertEquals(1, headingSpans.size)
        assertEquals(0, headingSpans[0].start)
        assertEquals(6, headingSpans[0].end)
    }

    @Test
    fun testProcessMarkdownInput_backspaceOnEmptyBlockquoteLineStart_clearsBlockquoteSpan() {
        val initialText = "Hello\n> "
        val state = HyphenTextState(initialText = initialText)
        state.setMarkdown(initialText)
        state.textFieldState.edit {
            this.selection = TextRange(6)
        }

        val bufferState = TextFieldState("Hello> ")
        bufferState.edit {
            processMarkdownInput(state = state, buffer = this)
        }

        assertEquals("Hello\n", bufferState.text.toString())
        assertTrue(state.spans.none { it.style is MarkupStyle.Blockquote })
    }

    @Test
    fun testProcessMarkdownInput_backspaceOnIndentedCheckboxPrefix_clearsPrefix() {
        val text = "  - [ ] Task"
        val state = HyphenTextState(initialText = text)
        state.textFieldState.edit {
            this.selection = TextRange(8)
        }

        val bufferState = TextFieldState("  - [ ]Task")
        bufferState.edit {
            processMarkdownInput(state = state, buffer = this)
        }

        assertEquals("  Task", bufferState.text.toString())
    }

    @Test
    fun testHandleEditorKey_readOnlyBlocksMutationsButAllowsEscape() {
        val state = HyphenTextState("Open [Docs](https://kotlinlang.org) now")
        val linkSpan = state.spans.first { it.style is MarkupStyle.Link }
        state.textFieldState.edit { selection = TextRange(0, 4) }
        state.updateSelection(TextRange(0, 4))

        assertTrue(!handleEditorKey(Key.B, isPrimaryModifier = true, isShift = false, isAlt = false, state = state, canEdit = false))
        assertTrue(!handleEditorKey(Key.Enter, isPrimaryModifier = false, isShift = false, isAlt = false, state = state, canEdit = false))
        assertTrue(!handleEditorKey(Key.Tab, isPrimaryModifier = false, isShift = false, isAlt = false, state = state, canEdit = false))
        assertTrue(!handleEditorKey(Key.K, isPrimaryModifier = true, isShift = false, isAlt = false, state = state, canEdit = false))
        assertTrue(state.spans.none { it.style == MarkupStyle.Bold })
        assertTrue(state.text == "Open Docs now")

        state.openSpanInteraction(linkSpan)
        assertTrue(handleEditorKey(Key.Escape, isPrimaryModifier = false, isShift = false, isAlt = false, state = state, canEdit = false))
        assertTrue(state.activeSpanInteraction == null)

        state.editLink(linkSpan)
        assertTrue(handleEditorKey(Key.Escape, isPrimaryModifier = false, isShift = false, isAlt = false, state = state, canEdit = false))
        assertTrue(state.activeLinkForEditing == null)
    }

    @Test
    fun testHandleEditorKey_singleLineAndEmptyTriggerEnter() {
        val state = HyphenTextState("Hello", listOf(TriggerConfig("@", "user")))
        state.textFieldState.edit { selection = TextRange(5) }
        state.updateSelection(TextRange(5))

        assertTrue(!handleEditorKey(Key.Enter, isPrimaryModifier = false, isShift = false, isAlt = false, state = state, isSingleLine = true))
        assertEquals("Hello", state.text)

        state.activateTrigger(TriggerConfig("@", "user"), "nomatch")
        state.suggestionCount = 0
        assertTrue(!handleEditorKey(Key.Enter, isPrimaryModifier = false, isShift = false, isAlt = false, state = state))
        assertTrue(!state.suggestionSelectionRequested)

        state.suggestionCount = 2
        assertTrue(handleEditorKey(Key.Enter, isPrimaryModifier = false, isShift = false, isAlt = false, state = state))
        assertTrue(state.suggestionSelectionRequested)
    }

    @Test
    fun testProcessMarkdownInput_pasteDividerWithLeadingNewline_preservesContent() {
        val text = "Hello"
        val state = HyphenTextState(initialText = text)
        state.textFieldState.setTextAndPlaceCursorAtEnd(text)

        val bufferState = TextFieldState(text)
        bufferState.edit {
            insert(length, "\n---")
            processMarkdownInput(state = state, buffer = this)
        }

        assertEquals("Hello\n---", bufferState.text.toString())
        assertTrue(state.spans.any { it.style is MarkupStyle.Passthrough && it.style.rawMarkdown == "---" })
    }

    @Test
    fun testProcessMarkdownInput_pasteLeadingNewlineOnListAndHeading_doesNotTriggerSoftEnter() {
        val listText = "- Item 1"
        val listState = HyphenTextState(initialText = listText)
        listState.textFieldState.setTextAndPlaceCursorAtEnd(listText)

        val listBuffer = TextFieldState(listText)
        listBuffer.edit {
            insert(length, "\n---\n")
            processMarkdownInput(state = listState, buffer = this)
        }

        assertEquals("- Item 1\n---\n", listBuffer.text.toString())
        assertTrue(listState.spans.any { it.style is MarkupStyle.Passthrough && it.style.rawMarkdown == "---" })

        val headingState = HyphenTextState(initialText = "Intro")
        headingState.textFieldState.setTextAndPlaceCursorAtEnd("Intro")

        val headingBuffer = TextFieldState("Intro")
        headingBuffer.edit {
            insert(length, "\n# Title")
            processMarkdownInput(state = headingState, buffer = this)
        }

        assertEquals("Intro\nTitle", headingBuffer.text.toString())
        assertTrue(headingState.spans.any { it.style is MarkupStyle.H1 })
    }

    @Test
    fun testHandleEditorKey_ctrlShiftEnter_insertsPlainNewlineAndRespectsSingleLine() {
        val bulletState = HyphenTextState("- Item 1")
        bulletState.textFieldState.edit { selection = TextRange(8) }
        bulletState.updateSelection(TextRange(8))

        assertTrue(
            handleEditorKey(
                key = Key.Enter,
                isPrimaryModifier = true,
                isShift = true,
                isAlt = false,
                state = bulletState,
            )
        )
        assertEquals("- Item 1\n", bulletState.text)

        val checkboxState = HyphenTextState("- [ ] Task 1")
        checkboxState.textFieldState.edit { selection = TextRange(12) }
        checkboxState.updateSelection(TextRange(12))

        assertTrue(
            handleEditorKey(
                key = Key.Enter,
                isPrimaryModifier = true,
                isShift = true,
                isAlt = false,
                state = checkboxState,
            )
        )
        assertEquals("- [ ] Task 1\n", checkboxState.text)

        val singleLineState = HyphenTextState("Hello")
        singleLineState.textFieldState.edit { selection = TextRange(5) }
        singleLineState.updateSelection(TextRange(5))

        assertTrue(
            !handleEditorKey(
                key = Key.Enter,
                isPrimaryModifier = true,
                isShift = true,
                isAlt = false,
                state = singleLineState,
                isSingleLine = true,
            )
        )
        assertEquals("Hello", singleLineState.text)
    }

    @Test
    fun testHandleEditorKey_ctrlAltShift_doesNotTriggerShiftShortcuts() {
        val state = HyphenTextState("Hello")
        state.textFieldState.edit { selection = TextRange(0, 5) }
        state.updateSelection(TextRange(0, 5))

        for (key in listOf(Key.Enter, Key.S, Key.H, Key.X, Key.Z)) {
            assertTrue(
                !handleEditorKey(
                    key = key,
                    isPrimaryModifier = true,
                    isShift = true,
                    isAlt = true,
                    state = state,
                )
            )
        }
        assertEquals("Hello", state.text)
        assertTrue(state.spans.isEmpty())
    }
}