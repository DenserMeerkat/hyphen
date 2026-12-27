package com.denser.hyphen.state

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.TextRange
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.model.TriggerConfig
import com.denser.hyphen.ui.internal.handleEditorKey
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class HyphenTextStateTest {

    // --- Helper for concise testing ---
    private fun HyphenTextState.select(start: Int, end: Int = start) {
        textFieldState.edit { selection = TextRange(start, end) }
        updateSelection(TextRange(start, end)) // Simulates the LaunchedEffect
    }

    @Test
    fun `init and setMarkdown parse formatting and manage history correctly`() {
        val state = HyphenTextState("**Hello**")

        assertEquals("Hello", state.text)
        assertTrue(state.hasStyle(MarkupStyle.Bold))
        assertFalse(state.canUndo)

        // Test the new setMarkdown API
        state.setMarkdown("_World_")
        assertEquals("World", state.text)
        assertTrue(state.hasStyle(MarkupStyle.Italic))
        assertFalse(state.hasStyle(MarkupStyle.Bold))
        assertFalse(state.canUndo) // History should be wiped clean
    }

    @Test
    fun `unfocused state retains last valid selection for toolbar actions`() {
        val state = HyphenTextState("Hello World")

        state.isFocused = true
        state.select(0, 5) // User highlights "Hello"

        state.isFocused = false // User clicks a toolbar button (focus lost)
        state.select(5, 5) // Native text field collapses cursor on focus loss

        state.toggleStyle(MarkupStyle.Bold) // Should still apply to the remembered "Hello"

        assertEquals("**Hello** World", state.toMarkdown())
    }

    @Test
    fun `inline styles toggle correctly and support typing overrides`() {
        val state = HyphenTextState("Hello")
        state.isFocused = true

        // 1. Apply span to selection
        state.select(0, 5)
        state.toggleStyle(MarkupStyle.Bold)
        assertEquals("**Hello**", state.toMarkdown())

        // 2. Remove span from selection
        state.toggleStyle(MarkupStyle.Bold)
        assertEquals("Hello", state.toMarkdown())

        // 3. Pending override on collapsed cursor
        state.select(5)
        state.toggleStyle(MarkupStyle.Italic)
        assertEquals(state.pendingOverrides[MarkupStyle.Italic], true)
        assertTrue(state.hasStyle(MarkupStyle.Italic))
    }

    @Test
    fun `block styles apply and remove prefixes`() {
        val state = HyphenTextState("Hello")
        state.isFocused = true
        state.select(0, 5)

        state.toggleStyle(MarkupStyle.BulletList)
        assertEquals("- Hello", state.text)
        assertTrue(state.hasStyle(MarkupStyle.BulletList))

        state.toggleStyle(MarkupStyle.BulletList)
        assertEquals("Hello", state.text)
        assertFalse(state.hasStyle(MarkupStyle.BulletList))
    }

    @Test
    fun `checkbox formatting acts as a block style via toggleStyle`() {
        val state = HyphenTextState("Clean dishes")
        state.isFocused = true
        state.select(0)

        // Add checkbox formatting
        state.toggleStyle(MarkupStyle.CheckboxUnchecked)
        assertEquals("- [ ] Clean dishes", state.text)
        assertTrue(state.hasStyle(MarkupStyle.CheckboxUnchecked))

        // Remove checkbox formatting
        state.toggleStyle(MarkupStyle.CheckboxUnchecked)
        assertEquals("Clean dishes", state.text)
        assertFalse(state.hasStyle(MarkupStyle.CheckboxUnchecked))
    }

    @Test
    fun `toggleCheckboxAtCursor switches state between checked and unchecked`() {
        val state = HyphenTextState("- [ ] Write tests")
        state.isFocused = true

        // Cursor is anywhere on the line
        state.select(10)

        // 1. Toggle to Checked
        state.toggleCheckbox()
        assertEquals("- [x] Write tests", state.text)
        assertTrue(state.hasStyle(MarkupStyle.CheckboxChecked))
        assertFalse(state.hasStyle(MarkupStyle.CheckboxUnchecked))

        // 2. Toggle back to Unchecked
        state.toggleCheckbox()
        assertEquals("- [ ] Write tests", state.text)
        assertTrue(state.hasStyle(MarkupStyle.CheckboxUnchecked))
        assertFalse(state.hasStyle(MarkupStyle.CheckboxChecked))
    }

    @Test
    fun `toggleCheckboxAtCursor does nothing on lines without checkboxes`() {
        val text = "Just a normal line"
        val state = HyphenTextState(text)
        state.isFocused = true
        state.select(5)

        state.toggleCheckbox()

        // Assert text hasn't changed
        assertEquals(text, state.text)
    }

    @Test
    fun `clearAllStyles punches holes in spans and handles pending overrides`() {
        val state = HyphenTextState("**Hello** *World*")
        state.isFocused = true

        // 1. Clear overlapping spans
        state.select(0, 11)
        state.clearAllStyles()
        assertEquals("Hello World", state.toMarkdown())

        // 2. Clear pending typing overrides
        state.select(5)
        state.toggleStyle(MarkupStyle.Bold) // Turns bold ON for next typed char
        state.clearAllStyles() // Should force bold OFF
        assertEquals(state.pendingOverrides[MarkupStyle.Bold], false)
    }

    @Test
    fun `undo and redo traverse history cleanly`() {
        val state = HyphenTextState("Hello")
        state.isFocused = true

        state.select(0, 5)
        state.toggleStyle(MarkupStyle.Bold)
        assertEquals("**Hello**", state.toMarkdown())

        state.undo()
        assertEquals("Hello", state.toMarkdown())
        assertTrue(state.canRedo)

        state.redo()
        assertEquals("**Hello**", state.toMarkdown())
    }

    @Test
    fun `toMarkdown clamps boundaries and serializes substrings accurately`() {
        val state = HyphenTextState("**Hello** World")

        // 1. Safely clamp out-of-bounds indices
        assertEquals("**Hello** World", state.toMarkdown(-5, 999))

        // 2. Serialize exact substring (preserves span formatting)
        assertEquals("**Hello**", state.toMarkdown(0, 5))
    }

    @Test
    fun `link style should not expand after space at the end`() {
        val state = HyphenTextState("google")
        state.isFocused = true
        state.select(0, 6)
        state.toggleStyle(MarkupStyle.Link("https://google.com"))

        // Ensure link is created
        assertEquals(1, state.spans.size)
        assertTrue(state.spans[0].style is MarkupStyle.Link)
        assertEquals(0, state.spans[0].start)
        assertEquals(6, state.spans[0].end)

        // Move cursor to end
        state.select(6)

        // Type a space
        state.textFieldState.edit {
            replace(6, 6, " ")
            selection = TextRange(7)
            state.processInput(this)
        }

        // Verify link has NOT expanded
        val linkSpan = state.spans.find { it.style is MarkupStyle.Link }
        assertEquals(0, linkSpan?.start)
        assertEquals(6, linkSpan?.end) // Should still be 6
    }

    @Test
    fun `updating a link display name and url updates correctly even when display text length increases`() {
        val state = HyphenTextState("Click here for info")
        state.isFocused = true
        state.select(6, 10) // "here"
        val linkStyle = MarkupStyle.Link("https://google.com")
        state.toggleStyle(linkStyle)

        val initialLink = state.spans.find { it.style is MarkupStyle.Link }!!
        assertEquals(6, initialLink.start)
        assertEquals(10, initialLink.end)

        // Update display text to "here now" (length increases from 4 to 8)
        state.updateLink(initialLink, "here now", "https://github.com")

        assertEquals("Click here now for info", state.text)
        val updatedLink = state.spans.find { it.style is MarkupStyle.Link }!!
        assertEquals(6, updatedLink.start)
        assertEquals(14, updatedLink.end)
        assertEquals("https://github.com", (updatedLink.style as MarkupStyle.Link).url)
    }

    @Test
    fun `link style should not expand when replacing suffix with space`() {
        // Test case for the fix: rawLengthDifference <= 0 but whitespace inserted
        val state = HyphenTextState("googleX")
        state.isFocused = true
        state.select(0, 6) // Link is "google"
        state.toggleStyle(MarkupStyle.Link("https://google.com"))

        // Select the "X" (index 6 to 7)
        state.select(6, 7)

        // Replace "X" with a space " "
        // previousText: "googleX" (len 7)
        // newText:      "google " (len 7)
        // rawLengthDifference = 0
        state.textFieldState.edit {
            replace(6, 7, " ")
            selection = TextRange(7)
            state.processInput(this)
        }

        // Verify link has NOT expanded to include the space
        val linkSpan = state.spans.find { it.style is MarkupStyle.Link }
        assertEquals(0, linkSpan?.start)
        assertEquals(6, linkSpan?.end) // Should still be 6
    }

    @Test
    fun `cursor snaps outside mention span when placed inside`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val state = HyphenTextState("Hello [@JohnDoe](mention:123)!", triggerConfigs)
        state.isFocused = true

        // The mention span is at 6..14 (length 8, "@JohnDoe")
        // Snapping from the left -> should snap to end of mention (14)
        state.select(10)
        assertEquals(14, state.selection.start)

        // Snapping from the right -> should snap to start of mention (6)
        state.textFieldState.edit { selection = TextRange(15) }
        state.updateSelection(TextRange(15)) // set lastCursorPosition to 15
        
        state.select(10)
        assertEquals(6, state.selection.start)
    }

    @Test
    fun `deleting a character inside mention deletes the entire mention`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val state = HyphenTextState("Hello [@JohnDoe](mention:123)!", triggerConfigs)
        state.isFocused = true

        // Mention is at 6..14. Backspace at the end deletes 'e' at index 13
        state.textFieldState.edit {
            replace(13, 14, "")
            selection = TextRange(13)
            state.processInput(this)
        }

        // Verify the entire mention is deleted
        assertEquals("Hello !", state.text)
        assertTrue(state.spans.none { it.style is MarkupStyle.Mention })
    }

    @Test
    fun `inserting text before mention shifts it without clearing it`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val state = HyphenTextState("[@JohnDoe](mention:123)", triggerConfigs)
        state.isFocused = true

        // Insert "@" at the start (index 0)
        state.textFieldState.edit {
            replace(0, 0, "@")
            selection = TextRange(1)
            state.processInput(this)
        }

        // Verify that the mention span shifted right to 1..9 and text is "@@JohnDoe"
        assertEquals("@@JohnDoe", state.text)
        val mentionSpan = state.spans.find { it.style is MarkupStyle.Mention }
        assertEquals(1, mentionSpan?.start)
        assertEquals(9, mentionSpan?.end)
    }

    @Test
    fun `inserting text after mention preserves it without clearing it`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val state = HyphenTextState("[@JohnDoe](mention:123)", triggerConfigs)
        state.isFocused = true

        // Insert "!" at the end (index 8)
        state.textFieldState.edit {
            replace(8, 8, "!")
            selection = TextRange(9)
            state.processInput(this)
        }

        // Verify that the mention span is preserved at 0..8 and text is "@JohnDoe!"
        assertEquals("@JohnDoe!", state.text)
        val mentionSpan = state.spans.find { it.style is MarkupStyle.Mention }
        assertEquals(0, mentionSpan?.start)
        assertEquals(8, mentionSpan?.end)
    }

    @Test
    fun `equal length replacement near mention does not delete mention`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val state = HyphenTextState("[@Alice](mention:123) ", triggerConfigs)
        state.isFocused = true

        state.textFieldState.edit {
            replace(6, 7, "\u00A0")
            selection = TextRange(6)
            state.processInput(this)
        }

        val mentionSpan = state.spans.find { it.style is MarkupStyle.Mention }
        assertNotNull(mentionSpan)
        assertEquals("@Alice", (mentionSpan.style as MarkupStyle.Mention).display)
        assertEquals(0, mentionSpan.start)
        assertEquals(6, mentionSpan.end)
    }

    @Test
    fun `autocorrection replacement near mention preserves mention`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val state = HyphenTextState("[@Alice](mention:123) spellingg", triggerConfigs)
        state.isFocused = true

        state.textFieldState.edit {
            replace(7, 16, "spelling")
            selection = TextRange(15)
            state.processInput(this)
        }

        assertEquals("@Alice spelling", state.text)
        val mentionSpan = state.spans.find { it.style is MarkupStyle.Mention }
        assertNotNull(mentionSpan)
        assertEquals("@Alice", (mentionSpan.style as MarkupStyle.Mention).display)
        assertEquals(0, mentionSpan.start)
        assertEquals(6, mentionSpan.end)
    }

    @Test
    fun `typing another trigger after a completed mention does not overwrite or destroy it`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val state = HyphenTextState("[@Alice](mention:123)", triggerConfigs)
        state.isFocused = true

        // Ensure the completed mention is correct initially
        assertEquals(1, state.spans.size)
        val mention = state.spans[0]
        assertEquals("123", (mention.style as MarkupStyle.Mention).id)
        assertEquals("@Alice", mention.style.display)
        assertEquals(0, mention.start)
        assertEquals(6, mention.end)

        // Type a space (so text is "@Alice ")
        state.textFieldState.edit {
            replace(6, 6, " ")
            selection = TextRange(7)
            state.processInput(this)
        }

        // Type "@" (so text is "@Alice @", creating activeTrigger)
        state.textFieldState.edit {
            replace(7, 7, "@")
            selection = TextRange(8)
            state.processInput(this)
        }

        // Verify the completed mention is preserved perfectly with its original ID "123"
        val mentionSpan = state.spans.find { it.style is MarkupStyle.Mention && it.style.id == "123" }
        assertEquals(0, mentionSpan?.start)
        assertEquals(6, mentionSpan?.end)

        // Verify that the new trigger span also exists with empty ID
        val triggerSpan = state.spans.find { it.style is MarkupStyle.Mention && it.style.id.isEmpty() }
        assertEquals(7, triggerSpan?.start)
        assertEquals(8, triggerSpan?.end)
    }

    @Test
    fun `typing characters inside a link does not create duplicate nested link spans`() {
        val state = HyphenTextState("[Links](https://github.com/densermeerkat/hyphen)")
        state.isFocused = true

        // Initial link check: span is at 0..5 ("Links")
        assertEquals(1, state.spans.size)
        assertTrue(state.spans[0].style is MarkupStyle.Link)
        assertEquals(0, state.spans[0].start)
        assertEquals(5, state.spans[0].end)

        // Place cursor at index 2 ("Li|nks") and type "a"
        state.textFieldState.edit {
            replace(2, 2, "a")
            selection = TextRange(3)
            state.processInput(this)
        }

        // Verify the text is "Lianks" and we still have exactly ONE link span spanning 0..6
        assertEquals("Lianks", state.text)
        val linkSpans = state.spans.filter { it.style is MarkupStyle.Link }
        assertEquals(1, linkSpans.size)
        assertEquals(0, linkSpans[0].start)
        assertEquals(6, linkSpans[0].end)
        assertEquals("https://github.com/densermeerkat/hyphen", (linkSpans[0].style as MarkupStyle.Link).url)
    }

    @Test
    fun `dragging selection over a completed mention does not delete it when non-breaking spaces are present`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val state = HyphenTextState("", triggerConfigs)
        state.isFocused = true

        // Complete a mention with a trailing non-breaking space (so text is "@Alice\u00A0")
        state.textFieldState.edit {
            replace(0, 0, "@Al")
            selection = TextRange(3)
            state.processInput(this)
        }
        state.completeMention("123", "@Alice") // Replaces "@Al" with "@Alice\u00A0"

        assertEquals("@Alice\u00A0", state.textFieldState.text.toString())
        assertEquals(1, state.spans.size)

        // Simulate dragging selection: change selection to select the mention (0..5) without text changes
        state.textFieldState.edit {
            selection = TextRange(0, 5)
            state.processInput(this)
        }

        // Verify the mention was NOT deleted
        assertEquals("@Alice\u00A0", state.textFieldState.text.toString())
        assertEquals(1, state.spans.size)
    }

    @Test
    fun `deleting a selection enclosing multiple mentions deletes them naturally without reverting`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val state = HyphenTextState("Hello [@Alice](mention:123) and [@Bob](mention:456)!", triggerConfigs)
        state.isFocused = true

        // Initial check: clean text is "Hello @Alice and @Bob!" (length 22)
        assertEquals("Hello @Alice and @Bob!", state.text)
        assertEquals(2, state.spans.filter { it.style is MarkupStyle.Mention }.size)

        // Select the entire text and delete it
        state.textFieldState.edit {
            replace(0, length, "")
            selection = TextRange(0)
            state.processInput(this)
        }

        // Verify the entire text is deleted successfully and no mentions remain (no revert occurred)
        assertEquals("", state.text)
        assertTrue(state.spans.none { it.style is MarkupStyle.Mention })
    }

    @Test
    fun `heading style hasStyle returns true at start of line`() {
        val state = HyphenTextState("# Title")
        state.isFocused = true

        // Position 0 is at the start of the line (before the first character)
        state.select(0)
        assertTrue(state.hasStyle(MarkupStyle.H1))
        assertFalse(state.hasStyle(MarkupStyle.H2))

        // Position 3 is in the middle of the title
        state.select(3)
        assertTrue(state.hasStyle(MarkupStyle.H1))

        // Toggle H2
        state.toggleStyle(MarkupStyle.H2)
        state.select(0)
        assertTrue(state.hasStyle(MarkupStyle.H2))
        assertFalse(state.hasStyle(MarkupStyle.H1))
    }

    @Test
    fun `heading pending override works on empty line`() {
        val state = HyphenTextState("")
        state.isFocused = true

        // Toggle H1 on an empty line
        state.toggleStyle(MarkupStyle.H1)
        assertTrue(state.hasStyle(MarkupStyle.H1))

        // Type a character
        state.textFieldState.edit {
            replace(0, 0, "A")
            selection = TextRange(1)
            state.processInput(this)
        }

        // Verify that the heading span is applied to the typed character
        val headingSpans = state.spans.filter { it.style is MarkupStyle.H1 }
        assertEquals(1, headingSpans.size)
        assertEquals(0, headingSpans[0].start)
        assertEquals(1, headingSpans[0].end)
    }

    @Test
    fun `heading pending overrides are cleared on newline`() {
        val state = HyphenTextState("")
        state.isFocused = true

        // Toggle H1 on an empty line
        state.toggleStyle(MarkupStyle.H1)
        assertTrue(state.hasStyle(MarkupStyle.H1))

        // Press Enter (insert a newline)
        state.textFieldState.edit {
            replace(0, 0, "\n")
            selection = TextRange(1)
            state.processInput(this)
        }

        // Verify that H1 pending override is cleared
        assertFalse(state.hasStyle(MarkupStyle.H1))
    }

    @Test
    fun `toggle H1 on H3 line replaces H3 with H1 even if H1 has pending override`() {
        val state = HyphenTextState("### Heading 3")
        state.isFocused = true

        // Simulate H1 in pending overrides (e.g. from a prior toggling action)
        state.toggleStyle(MarkupStyle.H1) // toggling H1 on the H3 line

        // Verify H3 is removed and H1 is active
        assertTrue(state.hasStyle(MarkupStyle.H1))
        assertFalse(state.hasStyle(MarkupStyle.H3))
        assertEquals(1, state.spans.size)
        assertEquals(MarkupStyle.H1, state.spans[0].style)
    }

    @Test
    fun `glide typing multi character insertion ending in space does not convert space to nbsp`() {
        val state = HyphenTextState("")
        state.isFocused = true

        state.textFieldState.edit {
            replace(0, 0, "hello ")
            selection = TextRange(6)
            state.processInput(this)
        }

        assertEquals("hello ", state.textFieldState.text.toString())
        assertFalse(state.textFieldState.text.toString().contains('\u00A0'))

        state.textFieldState.edit {
            replace(6, 6, "world ")
            selection = TextRange(12)
            state.processInput(this)
        }

        assertEquals("hello world ", state.textFieldState.text.toString())
        assertFalse(state.textFieldState.text.toString().contains('\u00A0'))
    }

    private fun HyphenTextState.typeAt(index: Int, value: String) {
        textFieldState.edit {
            replace(index, index, value)
            selection = TextRange(index + value.length)
            processInput(this)
        }
    }

    private fun HyphenTextState.deleteBefore(index: Int) {
        textFieldState.edit {
            replace(index - 1, index, "")
            selection = TextRange(index - 1)
            processInput(this)
        }
    }

    private fun HyphenTextState.styledText(style: MarkupStyle): List<String> =
        spans.filter { it.style == style }.sortedBy { it.start }.map { text.substring(it.start, it.end) }

    @Test
    fun `editing one quote line keeps the other quote lines`() {
        val state = HyphenTextState("> one\n> two\n> three")

        state.typeAt(11, "x")
        assertEquals(listOf("> one", "> twox", "> three"), state.styledText(MarkupStyle.Blockquote))

        state.deleteBefore(12)
        state.deleteBefore(11)
        assertEquals(listOf("> one", "> tw", "> three"), state.styledText(MarkupStyle.Blockquote))
    }

    @Test
    fun `typing on one list line keeps the other list lines`() {
        val checklist = HyphenTextState("- [ ] a\n- [x] b\n- [ ] c")
        checklist.typeAt(checklist.text.length, "d")
        assertEquals(listOf("- [ ] a", "- [ ] cd"), checklist.styledText(MarkupStyle.CheckboxUnchecked))
        assertEquals(listOf("- [x] b"), checklist.styledText(MarkupStyle.CheckboxChecked))

        val bullets = HyphenTextState("- a\n- b")
        bullets.typeAt(3, "x")
        assertEquals(listOf("- ax", "- b"), bullets.styledText(MarkupStyle.BulletList))

        val numbers = HyphenTextState("1. a\n2. b")
        numbers.typeAt(9, "x")
        assertEquals(listOf("1. a", "2. bx"), numbers.styledText(MarkupStyle.OrderedList))
    }

    @Test
    fun `typing on a plain line keeps block styles on other lines`() {
        val state = HyphenTextState("> quote\n- [ ] task\nplain")

        state.typeAt(state.text.length, "s")

        assertEquals("> quote\n- [ ] task\nplains", state.toMarkdown())
        assertEquals(listOf("> quote"), state.styledText(MarkupStyle.Blockquote))
        assertEquals(listOf("- [ ] task"), state.styledText(MarkupStyle.CheckboxUnchecked))
    }

    @Test
    fun `completing inline markdown shifts block styles below it`() {
        val state = HyphenTextState("==b=\n> two")

        state.typeAt(4, "=")

        assertEquals("b\n> two", state.text)
        assertEquals(listOf("> two"), state.styledText(MarkupStyle.Blockquote))
    }

    @Test
    fun `typing double and triple emphasis markers character by character resolves to bold and bold-italic`() {
        val boldState = HyphenTextState("")
        for (ch in "**bold**") {
            boldState.typeAt(boldState.text.length, ch.toString())
        }
        assertEquals("bold", boldState.text)
        assertEquals(listOf("bold"), boldState.styledText(MarkupStyle.Bold))
        assertTrue(boldState.spans.none { it.style == MarkupStyle.Italic })

        val bothState = HyphenTextState("")
        for (ch in "***both***") {
            bothState.typeAt(bothState.text.length, ch.toString())
        }
        assertEquals("both", bothState.text)
        assertEquals(listOf("both"), bothState.styledText(MarkupStyle.Bold))
        assertEquals(listOf("both"), bothState.styledText(MarkupStyle.Italic))
    }

    @Test
    fun `removing a quote prefix only unquotes that line`() {
        val state = HyphenTextState("> one\n> two")

        state.deleteBefore(8)

        assertEquals("> one\n>two", state.text)
        assertEquals(listOf("> one"), state.styledText(MarkupStyle.Blockquote))
    }

    @Test
    fun `typing new markdown on a line preserves existing inline spans on the same line`() {
        val state = HyphenTextState("**Hello** ")
        assertEquals("Hello ", state.text)
        assertEquals(listOf("Hello"), state.styledText(MarkupStyle.Bold))

        val input = "*world*"
        for (ch in input) {
            state.typeAt(state.text.length, ch.toString())
        }

        assertEquals("Hello world", state.text)
        assertEquals(listOf("Hello"), state.styledText(MarkupStyle.Bold))
        assertEquals(listOf("world"), state.styledText(MarkupStyle.Italic))
    }

    @Test
    fun `crlf line endings normalize cleanly on setMarkdown`() {
        val state = HyphenTextState("# Title\r\n> Quote\r\n**Bold**")
        assertEquals("Title\n> Quote\nBold", state.text)
        assertEquals(listOf("Title"), state.styledText(MarkupStyle.H1))
        assertEquals(listOf("> Quote"), state.styledText(MarkupStyle.Blockquote))
        assertEquals(listOf("Bold"), state.styledText(MarkupStyle.Bold))
    }

    @Test
    fun `typing a bare url character by character produces a single link span`() {
        val state = HyphenTextState("")
        for (ch in "https://example.com") {
            state.typeAt(state.text.length, ch.toString())
        }

        val links = state.spans.filter { it.style is MarkupStyle.Link }
        assertEquals(1, links.size)
        assertEquals(0, links[0].start)
        assertEquals(19, links[0].end)
        assertEquals("https://example.com", (links[0].style as MarkupStyle.Link).url)
    }

    @Test
    fun `typing heading prefix before existing bold does not produce out of bounds spans`() {
        val state = HyphenTextState("**Bold**")
        assertEquals("Bold", state.text)

        state.typeAt(0, "#")
        state.typeAt(1, " ")

        assertEquals("Bold", state.text)
        val bold = state.spans.find { it.style == MarkupStyle.Bold }
        val h1 = state.spans.find { it.style == MarkupStyle.H1 }
        assertNotNull(bold)
        assertNotNull(h1)
        assertEquals(0, bold.start)
        assertEquals(4, bold.end)
        assertEquals(0, h1.start)
        assertEquals(4, h1.end)
    }

    @Test
    fun `wrapping bold text in backticks strips conflicting bold inside inline code`() {
        val state = HyphenTextState("**word**")
        assertEquals("word", state.text)

        state.typeAt(0, "`")
        state.typeAt(state.text.length, "`")

        assertEquals("word", state.text)
        assertEquals(listOf("word"), state.styledText(MarkupStyle.InlineCode))
        assertTrue(state.spans.none { it.style == MarkupStyle.Bold })
    }

    @Test
    fun `opening, editing, and closing a fenced code block updates passthrough cleanly`() {
        val state = HyphenTextState("```\ncode\n\nmore")
        assertEquals(1, state.spans.count { it.style is MarkupStyle.Passthrough })

        state.typeAt(state.text.length, "\n```\n**Bold**")
        val passthroughs = state.spans.filter { it.style is MarkupStyle.Passthrough }
        assertEquals(1, passthroughs.size)
        assertEquals("```\ncode\n\nmore\n```", (passthroughs[0].style as MarkupStyle.Passthrough).rawMarkdown)
        assertEquals(listOf("Bold"), state.styledText(MarkupStyle.Bold))
    }

    @Test
    fun `scoped parsing works with trigger configs enabled`() {
        val state = HyphenTextState("**Hi** ", listOf(TriggerConfig("@", "user")))
        state.typeAt(state.text.length, "<u>u</u>")

        assertEquals("Hi u", state.text)
        assertEquals(listOf("Hi"), state.styledText(MarkupStyle.Bold))
        assertEquals(listOf("u"), state.styledText(MarkupStyle.Underline))
    }

    @Test
    fun `insertMention creates mention span, skips trigger activation, and supports undo`() {
        val state = HyphenTextState("Hello ", listOf(TriggerConfig("@", "user")))
        state.select(6)
        state.insertMention("@Alice", "user", "123")

        assertEquals("Hello @Alice", state.text)
        assertNull(state.activeTrigger)
        val mention = state.spans.find { it.style is MarkupStyle.Mention }?.style as? MarkupStyle.Mention
        assertEquals("123", mention?.id)
        assertEquals("Hello [@Alice](user:123)", state.toMarkdown())

        state.undo()
        assertEquals("Hello ", state.text)
        assertTrue(state.spans.none { it.style is MarkupStyle.Mention })
    }

    @Test
    fun `clearAllStyles preserves blocks mentions and passthrough spans`() {
        val state = HyphenTextState(
            "> **Quote** [@Alice](user:1)\n\n```\ncode\n```",
            listOf(TriggerConfig("@", "user")),
        )
        state.select(0, state.text.length)
        state.clearAllStyles()

        assertTrue(state.spans.none { it.style == MarkupStyle.Bold })
        assertEquals(1, state.spans.count { it.style is MarkupStyle.Blockquote })
        assertEquals(1, state.spans.count { it.style is MarkupStyle.Mention })
        assertEquals(1, state.spans.count { it.style is MarkupStyle.Passthrough })
    }

    @Test
    fun `updateLink drops stale internal inline formatting when shortened`() {
        val state = HyphenTextState("See [**here**](https://a.com)")
        val link = state.spans.first { it.style is MarkupStyle.Link }
        state.updateLink(link, "x", "https://b.com")

        assertEquals("See x", state.text)
        val updatedLink = state.spans.first { it.style is MarkupStyle.Link }
        assertEquals(4, updatedLink.start)
        assertEquals(5, updatedLink.end)
        assertTrue(state.spans.none { it.end > state.text.length })
        assertTrue(state.spans.none { it.style == MarkupStyle.Bold })
    }

    @Test
    fun `mid-document typing creates word-boundary undo snapshot on space`() {
        val state = HyphenTextState("start end")
        state.typeAt(5, "x")
        state.typeAt(6, "y")
        state.typeAt(7, " ")

        assertEquals("startxy  end", state.text)
        state.undo()
        assertEquals("startxy end", state.text)
    }

    @Test
    fun `undo dismisses activeTrigger and activeLinkForEditing`() {
        val state = HyphenTextState("See link", listOf(TriggerConfig("@", "user")))
        state.select(4, 8)
        state.toggleLink()
        state.typeAt(state.text.length, " @al")

        assertNotNull(state.activeLinkForEditing)
        assertNotNull(state.activeTrigger)

        state.undo()
        assertNull(state.activeTrigger)
        assertNull(state.activeLinkForEditing)
    }

    @Test
    fun `typing repeated unclosed trigger dismisses active trigger and skips bogus tag`() {
        val state = HyphenTextState("", listOf(TriggerConfig("#", "tag")))
        state.typeAt(0, "#")
        assertNotNull(state.activeTrigger)
        assertEquals("", state.activeTrigger?.query)

        state.typeAt(1, "#")
        assertNull(state.activeTrigger)

        state.typeAt(2, "unusualtag ")
        assertNull(state.activeTrigger)
        assertTrue(state.spans.none { it.style is MarkupStyle.Mention })

        val headingState = HyphenTextState("", listOf(TriggerConfig("#", "tag")))
        headingState.typeAt(0, "#")
        assertNotNull(headingState.activeTrigger)
        headingState.typeAt(1, "#")
        assertNull(headingState.activeTrigger)
        headingState.typeAt(2, " Heading 2")
        assertEquals("Heading 2", headingState.text)
        assertTrue(headingState.spans.any { it.style == MarkupStyle.H2 })
        assertTrue(headingState.spans.none { it.style is MarkupStyle.Mention })
    }

    @Test
    fun `collapsed inline toggleStyle and no-op toggleCheckbox preserve redo stack`() {
        val state = HyphenTextState("plain line")
        state.select(0, 5)
        state.toggleStyle(MarkupStyle.Bold)
        state.undo()
        assertTrue(state.canRedo)

        state.textFieldState.edit { selection = TextRange(2) }
        state.updateSelection(TextRange(2))
        state.toggleStyle(MarkupStyle.Italic)
        assertTrue(state.canRedo)
        assertEquals(true, state.pendingOverrides[MarkupStyle.Italic])

        state.toggleCheckbox(0)
        assertTrue(state.canRedo)
    }

    @Test
    fun `editing inside closed code fence body updates passthrough rawMarkdown and toMarkdown`() {
        val doc = "Intro\n```kotlin\nval x = 1\n```\nOutro"
        val state = HyphenTextState(doc)
        val insertPos = state.text.indexOf("1") + 1
        state.typeAt(insertPos, "0")

        val expected = "Intro\n```kotlin\nval x = 10\n```\nOutro"
        assertEquals(expected, state.text)
        assertEquals(expected, state.toMarkdown())
        val fence = state.spans.single { it.style is MarkupStyle.Passthrough }
        assertEquals("```kotlin\nval x = 10\n```", (fence.style as MarkupStyle.Passthrough).rawMarkdown)
    }

    @Test
    fun `typing on arrow prose and inside single-line blockquote preserves formatting`() {
        val doc = "Route a -> b quickly\n\n> Quoted **bold** text"
        val state = HyphenTextState(doc)
        state.typeAt(doc.indexOf("quickly") + 7, "!")
        assertTrue(state.spans.any { it.style == MarkupStyle.Blockquote })
        assertTrue(state.spans.any { it.style == MarkupStyle.Bold })

        val boldEnd = state.text.indexOf("text") + 4
        state.typeAt(boldEnd, "!")
        assertEquals("Route a -> b quickly!\n\n> Quoted bold text!", state.text)
        assertTrue(state.spans.any { it.style == MarkupStyle.Blockquote })
        assertTrue(state.spans.any { it.style == MarkupStyle.Bold })
    }

    @Test
    fun `toggleCodeBlock inserts empty fence on empty line and supports typing and unwrap`() {
        val state = HyphenTextState("")
        state.isFocused = true
        state.select(0)

        state.toggleCodeBlock()
        assertEquals("```\n\n```", state.text)
        assertEquals(TextRange(4), state.selection)
        assertTrue(state.isInCodeBlock())

        state.typeAt(4, "val a = 1")
        assertEquals("```\nval a = 1\n```", state.text)
        assertEquals("```\nval a = 1\n```", state.toMarkdown())

        state.toggleCodeBlock()
        assertEquals("val a = 1", state.text)
        assertFalse(state.isInCodeBlock())
    }

    @Test
    fun `toggleCodeBlock wraps current line preserves cursor unwraps language fence and supports single undo`() {
        val state = HyphenTextState("Hello\nWorld")
        state.isFocused = true
        state.select(2)

        state.toggleCodeBlock()
        assertEquals("```\nHello\n```\nWorld", state.text)
        assertEquals(TextRange(6), state.selection)
        assertTrue(state.isInCodeBlock())

        state.undo()
        assertEquals("Hello\nWorld", state.text)
        assertEquals(TextRange(2), state.selection)
        assertFalse(state.isInCodeBlock())

        state.redo()
        assertEquals("```\nHello\n```\nWorld", state.text)
        assertTrue(state.isInCodeBlock())

        val langState = HyphenTextState("Intro\n```kotlin\nval x = 1\n```\nOutro")
        langState.isFocused = true
        val pos = langState.text.indexOf("x")
        langState.select(pos)
        assertTrue(langState.isInCodeBlock())

        langState.toggleCodeBlock()
        assertEquals("Intro\nval x = 1\nOutro", langState.text)
        assertEquals(TextRange(langState.text.indexOf("x")), langState.selection)
        assertFalse(langState.isInCodeBlock())
    }

    @Test
    fun `toggleCodeBlock wraps multiline selection excludes trailing newline and clears inline styles`() {
        val state = HyphenTextState("# Title\n**bold** and `code`\nAfter")
        state.isFocused = true
        val selEnd = state.text.indexOf("After")
        state.select(0, selEnd)
        state.isFocused = false
        state.select(selEnd, selEnd)

        state.toggleCodeBlock()
        assertEquals("```\nTitle\nbold and code\n```\nAfter", state.text)
        assertTrue(state.isInCodeBlock())
        assertTrue(state.spans.none { it.style == MarkupStyle.H1 })
        assertTrue(state.spans.none { it.style == MarkupStyle.Bold })
        assertTrue(state.spans.none { it.style == MarkupStyle.InlineCode })
        assertEquals("```\nTitle\nbold and code\n```\nAfter", state.toMarkdown())
    }

    @Test
    fun `toggleCodeBlock uses longer fence when content contains triple backticks`() {
        val state = HyphenTextState("val marker = \"```\"")
        state.isFocused = true
        state.select(0)

        state.toggleCodeBlock()
        assertEquals("````\nval marker = \"```\"\n````", state.text)
        assertTrue(state.isInCodeBlock())
        val fence = state.spans.single { it.style is MarkupStyle.Passthrough }
        assertEquals(state.text, (fence.style as MarkupStyle.Passthrough).rawMarkdown)

        state.toggleCodeBlock()
        assertEquals("val marker = \"```\"", state.text)
        assertFalse(state.isInCodeBlock())
    }

    @Test
    fun `newline insert and delete inside closed code fence body preserves fence and typing delimiter reparses`() {
        val doc = "Intro\n```kotlin\nval a = 1\nval b = 2\n```\nOutro"
        val state = HyphenTextState(doc)
        val insertPos = state.text.indexOf("val b")
        state.textFieldState.edit {
            replace(insertPos, insertPos, "\n")
            selection = TextRange(insertPos + 1)
            state.processInput(this)
        }
        val expectedWithNl = "Intro\n```kotlin\nval a = 1\n\nval b = 2\n```\nOutro"
        assertEquals(expectedWithNl, state.text)
        assertEquals(expectedWithNl, state.toMarkdown())
        val fenceAfterInsert = state.spans.single { it.style is MarkupStyle.Passthrough }
        assertEquals("```kotlin\nval a = 1\n\nval b = 2\n```", (fenceAfterInsert.style as MarkupStyle.Passthrough).rawMarkdown)

        state.textFieldState.edit {
            replace(insertPos, insertPos + 1, "")
            selection = TextRange(insertPos)
            state.processInput(this)
        }
        assertEquals(doc, state.text)
        assertEquals(doc, state.toMarkdown())
        val fenceAfterDelete = state.spans.single { it.style is MarkupStyle.Passthrough }
        assertEquals("```kotlin\nval a = 1\nval b = 2\n```", (fenceAfterDelete.style as MarkupStyle.Passthrough).rawMarkdown)

        // Typing a closing delimiter line-by-char inside the body must fall back to reparsing.
        state.textFieldState.edit {
            replace(insertPos, insertPos, "\n")
            selection = TextRange(insertPos + 1)
            state.processInput(this)
        }
        val delimPos = insertPos
        for (i in 0 until 3) {
            val pos = delimPos + i
            state.textFieldState.edit {
                replace(pos, pos, "`")
                selection = TextRange(pos + 1)
                state.processInput(this)
            }
        }
        val expectedSplit = "Intro\n```kotlin\nval a = 1\n```\nval b = 2\n```\nOutro"
        assertEquals(expectedSplit, state.text)
        val firstFence = state.spans.first { it.style is MarkupStyle.Passthrough }
        assertEquals("```kotlin\nval a = 1\n```", (firstFence.style as MarkupStyle.Passthrough).rawMarkdown)
    }

    @Test
    fun `typing plain prose at end invalidates markdown cache without bumping spansVersion`() {
        val state = HyphenTextState("**Bold** tail")
        assertEquals("**Bold** tail", state.toMarkdown())
        val versionBefore = state.spansVersion
        state.typeAt(state.text.length, "!")
        assertEquals(versionBefore, state.spansVersion)
        assertEquals("**Bold** tail!", state.toMarkdown())

        // Editing before the bold span shifts it, so spansVersion must advance.
        state.typeAt(0, "X")
        assertTrue(state.spansVersion > versionBefore)
        assertEquals("X**Bold** tail!", state.toMarkdown())
    }

    @Test
    fun `TriggerScanner respects unsorted triggers, repeated chars, and completed mentions`() {
        val configs = listOf(
            TriggerConfig("@", "user"),
            TriggerConfig("@@", "team"),
        )
        val mention = MarkupStyleRange(MarkupStyle.Mention(id = "1", display = "@alice", scheme = "user"), 0, 6)
        assertEquals(
            null,
            TriggerScanner.resolveActiveTrigger("@alice_x", cursor = 8, activeTrigger = null, triggerConfigs = configs, spans = listOf(mention)),
        )
        val team = TriggerScanner.resolveActiveTrigger("hi @@eng", cursor = 8, activeTrigger = null, triggerConfigs = configs, spans = emptyList())
        assertEquals("team", team?.config?.scheme)
        assertEquals("eng", team?.query)
        val user = TriggerScanner.resolveActiveTrigger("hi @bob", cursor = 7, activeTrigger = null, triggerConfigs = configs, spans = emptyList())
        assertEquals("user", user?.config?.scheme)
        assertEquals("bob", user?.query)
        assertEquals(
            null,
            TriggerScanner.resolveActiveTrigger("hi @@", cursor = 4, activeTrigger = null, triggerConfigs = configs, spans = emptyList()),
        )
    }

    @Test
    fun `insertHorizontalRule handles empty doc, Setext guard, blank line, selection, consecutive inserts, and undo`() {
        val empty = HyphenTextState("")
        empty.isFocused = true
        empty.select(0)
        empty.insertHorizontalRule()
        assertEquals("---\n", empty.text)
        assertEquals(TextRange(4), empty.selection)
        assertTrue(empty.spans.any { it.style is MarkupStyle.Passthrough && it.style.rawMarkdown == "---" })
        assertTrue(empty.spans.none { it.style == MarkupStyle.H2 })

        // On a new line immediately after text, must add a blank line so CommonMark does not emit H2.
        val afterNewline = HyphenTextState("Hello\n")
        afterNewline.isFocused = true
        afterNewline.select(6)
        afterNewline.insertHorizontalRule()
        assertEquals("Hello\n\n---\n", afterNewline.text)
        assertTrue(afterNewline.spans.none { it.style == MarkupStyle.H2 })
        assertTrue(afterNewline.spans.any { it.style is MarkupStyle.Passthrough && it.style.rawMarkdown == "---" })

        afterNewline.insertHorizontalRule()
        assertEquals("Hello\n\n---\n\n---\n", afterNewline.text)
        assertEquals(2, afterNewline.spans.count { it.style is MarkupStyle.Passthrough })

        afterNewline.undo()
        assertEquals("Hello\n\n---\n", afterNewline.text)

        // Already preceded by a blank line -> no extra blank line.
        val afterBlank = HyphenTextState("Hello\n\n")
        afterBlank.isFocused = true
        afterBlank.select(7)
        afterBlank.insertHorizontalRule()
        assertEquals("Hello\n\n---\n", afterBlank.text)

        // Replacing a selection mid-line inserts blank line before HR and moves cursor after it.
        val replacing = HyphenTextState("Hello world")
        replacing.isFocused = true
        replacing.select(5, 11)
        replacing.insertHorizontalRule()
        assertEquals("Hello\n\n---\n", replacing.text)
        assertEquals(TextRange(11), replacing.selection)
    }

    @Test
    fun `historyEnabled false clears internal stack keeps flags false and still emits checkpoints`() {
        val state = HyphenTextState("Hello")
        state.isFocused = true
        state.select(0, 5)
        state.toggleStyle(MarkupStyle.Bold)
        assertTrue(state.canUndo)

        state.undo()
        assertTrue(state.canRedo)

        val events = mutableListOf<Pair<HyphenSnapshot, Boolean>>()
        state.onCheckpoint = { snap, force -> events += snap to force }
        state.historyEnabled = false

        assertFalse(state.canUndo)
        assertFalse(state.canRedo)

        state.select(0, 5)
        state.toggleStyle(MarkupStyle.Bold)
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)
        assertEquals(1, events.size)
        assertEquals(true, events[0].second)
        assertEquals("Hello", events[0].first.data.text)
        assertTrue(events[0].first.data.spans.isEmpty())

        // No-op when internal history is disabled.
        state.undo()
        assertEquals("Hello", state.text)
        assertTrue(state.hasStyle(MarkupStyle.Bold))
    }

    @Test
    fun `external history emits accurate force flags and pre-edit snapshots for discrete ops`() {
        val state = HyphenTextState("")
        state.isFocused = true
        val events = mutableListOf<Pair<HyphenSnapshot, Boolean>>()
        state.onCheckpoint = { snap, force -> events += snap to force }
        state.historyEnabled = false

        // First plain char emits force = true; next plain char emits force = false.
        state.typeAt(0, "a")
        state.typeAt(1, "b")
        // Space and newline are word boundaries -> force = true.
        state.typeAt(2, " ")
        state.typeAt(3, "c")
        state.typeAt(4, "\n")
        // Paste (length diff > 1) -> force = true.
        state.typeAt(5, "hi")

        assertEquals(listOf(true, false, true, false, true, true), events.map { it.second })
        assertEquals(listOf("", "a", "ab", "ab ", "ab c", "ab c\n"), events.map { it.first.data.text })

        // Formatting toggle, checkbox toggle, code block toggle, and HR all emit force = true with pre-edit snapshot.
        events.clear()
        state.select(0, 2)
        state.toggleStyle(MarkupStyle.Bold)
        assertEquals(1, events.size)
        assertEquals(true, events[0].second)
        assertTrue(events[0].first.data.spans.isEmpty())

        events.clear()
        state.setMarkdown("- [ ] task")
        state.isFocused = true
        state.select(6)
        state.toggleCheckbox()
        assertEquals(1, events.size)
        assertEquals(true, events[0].second)
        assertEquals("- [ ] task", events[0].first.data.text)
        assertEquals("- [x] task", state.text)

        events.clear()
        state.select(0)
        state.toggleCodeBlock()
        assertEquals(1, events.size)
        assertEquals(true, events[0].second)
        assertEquals("- [x] task", events[0].first.data.text)
        assertTrue(state.isInCodeBlock())

        events.clear()
        state.select(state.text.length)
        state.insertHorizontalRule()
        // insertHorizontalRule calls saveSnapshot before processInput, which emits the same pre-edit snapshot again.
        assertEquals(2, events.size)
        assertEquals(events[0], events[1])
        assertEquals(true, events[0].second)
        assertTrue(events[0].first.data.text.endsWith("```"))
        assertTrue(state.text.endsWith("---\n"))
    }

    @Test
    fun `internal debounce does not suppress onCheckpoint and disabled mode without listener stays idle`() {
        val state = HyphenTextState("")
        state.isFocused = true
        val events = mutableListOf<Pair<HyphenSnapshot, Boolean>>()
        state.onCheckpoint = { snap, force -> events += snap to force }

        // With historyEnabled = true, rapid plain typing still emits every checkpoint.
        state.typeAt(0, "a")
        state.typeAt(1, "b")
        state.typeAt(2, "c")
        assertEquals(listOf(true, false, false), events.map { it.second })

        // With historyEnabled = false and onCheckpoint = null, hasEmittedCheckpoint must not advance.
        state.clearHistory()
        state.historyEnabled = false
        state.onCheckpoint = null
        state.typeAt(3, "d")
        assertFalse(state.canUndo)

        events.clear()
        state.onCheckpoint = { snap, force -> events += snap to force }
        state.typeAt(4, "e")
        assertEquals(listOf(true), events.map { it.second })
        assertEquals("abcd", events[0].first.data.text)
    }

    @Test
    fun `snapshot and restore preserve text selection spans clear transient state and skip checkpoints`() {
        val state = HyphenTextState("**Hello** world", initialTriggerConfigs = listOf(TriggerConfig("@", "user")))
        state.isFocused = true
        state.select(0, 5)
        val saved = state.snapshot()

        val events = mutableListOf<HyphenSnapshot>()
        state.historyEnabled = false
        state.onCheckpoint = { snap, _ -> events += snap }

        state.select(5)
        state.toggleStyle(MarkupStyle.Italic)
        state.isFocused = false
        state.select(10)
        state.typeAt(10, "!")
        state.activateTrigger(TriggerConfig("@", "user"), "al")

        assertTrue(state.pendingOverrides.isNotEmpty())
        assertNotNull(state.activeTrigger)
        assertTrue(events.isNotEmpty())

        events.clear()
        state.restore(saved)

        assertEquals("Hello world", state.text)
        assertEquals(TextRange(0, 5), state.selection)
        assertEquals("**Hello** world", state.toMarkdown())
        assertTrue(state.pendingOverrides.isEmpty())
        assertNull(state.activeTrigger)
        assertTrue(events.isEmpty())

        // Remembered unfocused selection should have been cleared by restore().
        state.select(11, 11)
        state.toggleStyle(MarkupStyle.Italic)
        assertEquals(state.pendingOverrides[MarkupStyle.Italic], true)
    }

    @Test
    fun `HyphenSnapshot uses value equality for text selection and spans`() {
        val state = HyphenTextState("**Hi**")
        state.select(0, 2)
        val a = state.snapshot()
        val b = state.snapshot()
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())

        state.select(1, 2)
        assertNotEquals(a, state.snapshot())

        state.select(0, 2)
        state.toggleStyle(MarkupStyle.Bold)
        assertNotEquals(a, state.snapshot())

        state.toggleStyle(MarkupStyle.Bold)
        state.typeAt(2, "!")
        state.select(0, 2)
        assertNotEquals(a, state.snapshot())
    }

    @Test
    fun `onUndo and onRedo intercept programmatic calls and keyboard shortcuts`() {
        val state = HyphenTextState("Hello")
        state.isFocused = true
        var undoCalls = 0
        var redoCalls = 0
        state.onUndo = { undoCalls++ }
        state.onRedo = { redoCalls++ }

        state.undo()
        state.redo()
        assertTrue(handleEditorKey(Key.Z, isPrimaryModifier = true, isShift = false, isAlt = false, state = state))
        assertTrue(handleEditorKey(Key.Y, isPrimaryModifier = true, isShift = false, isAlt = false, state = state))
        assertTrue(handleEditorKey(Key.Z, isPrimaryModifier = true, isShift = true, isAlt = false, state = state))

        assertEquals(2, undoCalls)
        assertEquals(3, redoCalls)
    }

    @Test
    fun `fake global stack interleaves Hyphen edits and external metadata edits`() {
        data class Entry(val title: String, val editor: HyphenSnapshot)

        val state = HyphenTextState("Body")
        state.isFocused = true
        state.historyEnabled = false

        var title = "Note"
        val undoStack = mutableListOf<Entry>()
        val redoStack = mutableListOf<Entry>()

        fun push(entry: Entry) {
            if (undoStack.lastOrNull() == entry) return
            undoStack += entry
            redoStack.clear()
        }

        state.onCheckpoint = { snap, force ->
            if (force || undoStack.isEmpty()) {
                push(Entry(title, snap))
            }
        }
        state.onUndo = {
            if (undoStack.isNotEmpty()) {
                redoStack += Entry(title, state.snapshot())
                val prev = undoStack.removeAt(undoStack.lastIndex)
                title = prev.title
                state.restore(prev.editor)
            }
        }
        state.onRedo = {
            if (redoStack.isNotEmpty()) {
                undoStack += Entry(title, state.snapshot())
                val next = redoStack.removeAt(redoStack.lastIndex)
                title = next.title
                state.restore(next.editor)
            }
        }

        // 1. Edit body text via word boundary followed by single-char typing.
        state.typeAt(4, " ")
        state.typeAt(5, "o")
        state.typeAt(6, "n")
        state.typeAt(7, "e")

        // 2. Edit external title metadata.
        push(Entry(title, state.snapshot()))
        title = "Note 2"

        // 3. Apply bold to "Body".
        state.select(0, 4)
        state.toggleStyle(MarkupStyle.Bold)

        assertEquals("Note 2", title)
        assertEquals("**Body** one", state.toMarkdown())

        state.undo()
        assertEquals("Note 2", title)
        assertEquals("Body one", state.toMarkdown())

        state.undo()
        assertEquals("Note", title)
        assertEquals("Body one", state.toMarkdown())

        state.undo()
        assertEquals("Note", title)
        assertEquals("Body", state.toMarkdown())

        state.redo()
        assertEquals("Note", title)
        assertEquals("Body one", state.toMarkdown())

        state.redo()
        assertEquals("Note 2", title)
        assertEquals("Body one", state.toMarkdown())

        state.redo()
        assertEquals("Note 2", title)
        assertEquals("**Body** one", state.toMarkdown())
    }

    @Test
    fun `setMarkdown and clearHistory reset checkpoint tracking`() {
        val state = HyphenTextState("")
        state.isFocused = true
        state.historyEnabled = false
        val forces = mutableListOf<Boolean>()
        state.onCheckpoint = { _, force -> forces += force }

        state.typeAt(0, "a")
        state.typeAt(1, "b")
        assertEquals(listOf(true, false), forces)

        forces.clear()
        state.clearHistory()
        state.typeAt(2, "c")
        state.typeAt(3, "d")
        assertEquals(listOf(true, false), forces)

        forces.clear()
        state.setMarkdown("new")
        state.isFocused = true
        state.typeAt(3, "x")
        state.typeAt(4, "y")
        assertEquals(listOf(true, false), forces)
    }
}
