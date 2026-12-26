package com.denser.hyphen.state

import androidx.compose.ui.text.TextRange
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.TriggerConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HyphenTextStateQueriesTest {

    private val triggers = listOf(
        TriggerConfig("@", "user"),
        TriggerConfig("#", "tag"),
    )

    @Test
    fun `mentions filters drafts and supports scheme filtering`() {
        val state = HyphenTextState("Hi [@Alice](user:1) and #bug and @bob", triggers)
        state.textFieldState.edit {
            val end = length
            replace(end, end, " @al")
            selection = TextRange(length)
            state.processInput(this)
        }
        assertNotNull(state.activeTrigger)

        val all = state.mentions()
        assertEquals(3, all.size)
        assertEquals(listOf("@Alice", "#bug", "@bob"), all.map { state.textOf(it) })
        assertTrue(all.zipWithNext().all { (a, b) -> a.start <= b.start })

        val users = state.mentions(scheme = "user")
        assertEquals(2, users.size)
        assertEquals(listOf("1", "bob"), users.map { (it.style as MarkupStyle.Mention).id })

        val tags = state.mentions(scheme = "tag")
        assertEquals(1, tags.size)
        assertEquals("bug", (tags.single().style as MarkupStyle.Mention).id)
    }

    @Test
    fun `links headings and checkboxes filter and sort accurately`() {
        val md = """
            # Title
            ## Subtitle
            See [Docs](https://kotlinlang.org) and [**Site**](https://example.com)
            - [ ] Todo
            - [x] Done
        """.trimIndent()
        val state = HyphenTextState(md)

        val links = state.links()
        assertEquals(2, links.size)
        assertEquals(listOf("Docs", "Site"), links.map { state.textOf(it) })

        assertEquals(2, state.headings().size)
        assertEquals(listOf("Title"), state.headings(1..1).map { state.textOf(it) })
        assertEquals(listOf("Subtitle"), state.headings(2..3).map { state.textOf(it) })
        assertTrue(state.headings(4..6).isEmpty())

        assertEquals(2, state.checkboxes().size)
        assertEquals(1, state.checkboxes(checked = true).size)
        assertEquals(1, state.checkboxes(checked = false).size)
    }

    @Test
    fun `plainText strips inline syntax block prefixes code fences and horizontal rules`() {
        val md = """
            # Heading
            **Bold** and *italic* and [Link](https://example.com)
            - Bullet
              - Nested bullet
            1. Ordered
            > Quote
            - [ ] Unchecked
              - [x] Checked
            ---
            ```kotlin
            - keep me
            > keep me too
            ```
            | A | B |
            | --- | --- |
            | 1 | 2 |
        """.trimIndent()
        val state = HyphenTextState(md)

        val expected = """
            Heading
            Bold and italic and Link
            Bullet
              Nested bullet
            Ordered
            Quote
            Unchecked
              Checked
            - keep me
            > keep me too
            | A | B |
            | --- | --- |
            | 1 | 2 |
        """.trimIndent()

        assertEquals(expected, state.plainText())
    }

    @Test
    fun `plainText handles horizontal rules and empty fences cleanly`() {
        assertEquals("", HyphenTextState("---").plainText())
        assertEquals(0, HyphenTextState("---").lineCount())
        assertEquals("foo\nbar", HyphenTextState("foo\n---\nbar").plainText())
        assertEquals("foo", HyphenTextState("foo\n---").plainText())
        assertEquals("", HyphenTextState("```\n```").plainText())
        assertEquals("foo\nbar", HyphenTextState("foo\n```\n```\nbar").plainText())
    }

    @Test
    fun `counts and documentStats match plainText and spans`() {
        assertEquals(0, HyphenTextState("").characterCount())
        assertEquals(0, HyphenTextState("").wordCount())
        assertEquals(0, HyphenTextState("").lineCount())

        val md = """
            # Hi
            **Hello** [@Alice](user:1) [Docs](https://kotlinlang.org)
            - [ ] One
            - [x] Two
            ---
            End
        """.trimIndent()
        val state = HyphenTextState(md, triggers)
        val plain = state.plainText()

        assertEquals(
            "Hi\nHello @Alice Docs\nOne\nTwo\nEnd",
            plain,
        )
        assertEquals(plain.count { it != '\n' }, state.characterCount())
        assertEquals(plain.count { !it.isWhitespace() }, state.characterCount(includeWhitespace = false))
        assertEquals(7, state.wordCount())
        assertEquals(5, state.lineCount())

        val stats = state.documentStats()
        assertEquals(
            HyphenDocumentStats(
                characterCount = state.characterCount(),
                wordCount = 7,
                lineCount = 5,
                mentionCount = 1,
                linkCount = 1,
                headingCount = 1,
                checkedCount = 1,
                uncheckedCount = 1,
            ),
            stats,
        )
    }
}
