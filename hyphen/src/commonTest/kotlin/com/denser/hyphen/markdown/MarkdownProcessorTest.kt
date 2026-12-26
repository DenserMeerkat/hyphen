package com.denser.hyphen.markdown

import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.TriggerConfig
import com.denser.hyphen.ui.internal.VisualTransform
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.Test

class MarkdownProcessorTest {

    @Test
    fun `process returns null when no markdown syntax is present`() {
        val text = "Just a normal string without formatting."
        val result = MarkdownProcessor.process(text, cursorPosition = 5)

        assertNull(result, "Processor should return null to avoid unnecessary recompositions")
    }

    @Test
    fun `process correctly strips inline markdown and generates accurate spans`() {
        // Raw text: "Hello **World**" (15 chars)
        // Clean text: "Hello World" (11 chars)
        val text = "Hello **World**"
        val result = MarkdownProcessor.process(text, cursorPosition = 0)

        assertNotNull(result)
        assertEquals("Hello World", result.cleanText)

        assertEquals(1, result.newSpans.size)
        val span = result.newSpans.first()

        assertEquals(MarkupStyle.Bold, span.style)
        assertEquals(6, span.start) // 'W' is at index 6
        assertEquals(11, span.end)  // 'd' ends at index 11
    }

    @Test
    fun `process handles multiple inline styles sequentially`() {
        // Raw text: "**Bold** and *Italic*"
        val text = "**Bold** and *Italic*"
        val result = MarkdownProcessor.process(text, cursorPosition = 0)

        assertNotNull(result)
        assertEquals("Bold and Italic", result.cleanText)
        assertEquals(2, result.newSpans.size)

        val boldSpan = result.newSpans.find { it.style == MarkupStyle.Bold }
        val italicSpan = result.newSpans.find { it.style == MarkupStyle.Italic }

        assertNotNull(boldSpan)
        assertEquals(0, boldSpan.start)
        assertEquals(4, boldSpan.end) // "Bold"

        assertNotNull(italicSpan)
        assertEquals(9, italicSpan.start)
        assertEquals(15, italicSpan.end) // "Italic"
    }

    @Test
    fun `process preserves block prefixes in text but still applies spans`() {
        val textsAndStyles = listOf(
            "- Bullet" to MarkupStyle.BulletList,
            "> Quote" to MarkupStyle.Blockquote,
            "1. Ordered" to MarkupStyle.OrderedList
        )

        for ((text, expectedStyle) in textsAndStyles) {
            val result = MarkdownProcessor.process(text, cursorPosition = 0)

            assertNotNull(result, "Failed on: $text")
            // Block styles should NOT strip the prefix from the cleanText
            assertEquals(text, result.cleanText)

            assertEquals(1, result.newSpans.size)
            val span = result.newSpans.first()
            assertEquals(expectedStyle, span.style)
            assertEquals(0, span.start)
            assertEquals(text.length, span.end)
        }
    }

    @Test
    fun `process identifies checkbox block styles`() {
        val textsAndStyles = listOf(
            "- [ ] Unchecked task" to MarkupStyle.CheckboxUnchecked,
            "- [x] Checked task" to MarkupStyle.CheckboxChecked,
            "* [X] Another checked" to MarkupStyle.CheckboxChecked
        )

        for ((text, expectedStyle) in textsAndStyles) {
            val result = MarkdownProcessor.process(text, cursorPosition = 0)

            assertNotNull(result, "Failed on: $text")

            // Checkbox block styles should preserve the prefix
            assertEquals(text, result.cleanText)

            // Checkboxes should generate only the specific Checkbox span and NOT a BulletList span.
            val checkboxSpan = result.newSpans.find { it.style == expectedStyle }
            assertNotNull(checkboxSpan, "Missing expected $expectedStyle for text: $text")
            assertEquals(0, checkboxSpan.start)
            assertEquals(text.length, checkboxSpan.end)

            val bulletSpan = result.newSpans.find { it.style == MarkupStyle.BulletList }
            assertNull(bulletSpan, "Checkbox should not generate a BulletList span for text: $text")
        }
    }

    @Test
    fun `cursor shifts correctly when typing AFTER an inline markdown block`() {
        // Raw text: "**abc**d"
        // Let's say the cursor is at the very end (index 8)
        val text = "**abc**d"
        val result = MarkdownProcessor.process(text, cursorPosition = 8)

        assertNotNull(result)
        assertEquals("abcd", result.cleanText)

        // The ** (2) and ** (2) were removed, so the cursor should shift left by 4
        assertEquals(4, result.newCursorPosition)
    }

    @Test
    fun `cursor shifts correctly when typing INSIDE an inline markdown block`() {
        // Raw text: "**ab**"
        // Cursor is between 'a' and 'b' (index 3)
        val text = "**ab**"
        val result = MarkdownProcessor.process(text, cursorPosition = 3)

        assertNotNull(result)
        assertEquals("ab", result.cleanText)

        // The prefix ** (2 chars) was removed to the left of the cursor.
        // The cursor should shift left by 2.
        assertEquals(1, result.newCursorPosition)
    }

    @Test
    fun `cursor snaps safely if caught INSIDE a deleted markdown tag`() {
        // Raw text: "**abc**"
        // Cursor is right in the middle of the ending tag (index 6, between the * and *)
        val text = "**abc**"
        val result = MarkdownProcessor.process(text, cursorPosition = 6)

        assertNotNull(result)
        // Cursor should snap safely to the end of the inner text
        assertEquals(3, result.newCursorPosition)
    }

    @Test
    fun `process parses dynamic mention and resolves correct span and clean text`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val text = "[John Doe](mention:123)"
        val result = MarkdownProcessor.process(text, cursorPosition = 0, triggerConfigs = triggerConfigs)

        assertNotNull(result)
        assertEquals("John Doe", result.cleanText)
        assertEquals(1, result.newSpans.size)

        val span = result.newSpans.first()
        assertEquals(MarkupStyle.Mention(display = "John Doe", scheme = "mention", id = "123"), span.style)
        assertEquals(0, span.start)
        assertEquals(8, span.end)
    }

    @Test
    fun `process parses dynamic mention and shifts downstream spans correctly`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val text = "[John Doe](mention:123) and **Bold**"
        val result = MarkdownProcessor.process(text, cursorPosition = 0, triggerConfigs = triggerConfigs)

        assertNotNull(result)
        assertEquals("John Doe and Bold", result.cleanText)
        assertEquals(2, result.newSpans.size)

        val mentionSpan = result.newSpans.find { it.style is MarkupStyle.Mention }
        val boldSpan = result.newSpans.find { it.style == MarkupStyle.Bold }

        assertNotNull(mentionSpan)
        assertEquals(0, mentionSpan.start)
        assertEquals(8, mentionSpan.end)

        assertNotNull(boldSpan)
        assertEquals(13, boldSpan.start)
        assertEquals(17, boldSpan.end)
    }

    @Test
    fun `process parses multiple dynamic mentions in a single line`() {
        val triggerConfigs = listOf(TriggerConfig(trigger = "@", scheme = "mention"))
        val text = "[Alice](mention:1) and [Bob](mention:2)"
        val result = MarkdownProcessor.process(text, cursorPosition = 0, triggerConfigs = triggerConfigs)

        assertNotNull(result)
        assertEquals("Alice and Bob", result.cleanText)
        assertEquals(2, result.newSpans.size)

        val aliceSpan = result.newSpans.find { (it.style as? MarkupStyle.Mention)?.id == "1" }
        val bobSpan = result.newSpans.find { (it.style as? MarkupStyle.Mention)?.id == "2" }

        assertNotNull(aliceSpan)
        assertEquals(0, aliceSpan.start)
        assertEquals(5, aliceSpan.end)

        assertNotNull(bobSpan)
        assertEquals(10, bobSpan.start)
        assertEquals(13, bobSpan.end)
    }

    @Test
    fun `process handles nested inline styles correctly`() {
        val text = "***<u>nestedformatting</u>***"
        val result = MarkdownProcessor.process(text, cursorPosition = 0)
        assertNotNull(result)
        assertEquals("nestedformatting", result.cleanText)
        assertEquals(3, result.newSpans.size)

        val boldSpan = result.newSpans.find { it.style == MarkupStyle.Bold }
        val italicSpan = result.newSpans.find { it.style == MarkupStyle.Italic }
        val underlineSpan = result.newSpans.find { it.style == MarkupStyle.Underline }

        assertNotNull(boldSpan)
        assertNotNull(italicSpan)
        assertNotNull(underlineSpan)
    }

    @Test
    fun `parses bold with double asterisks and double underscores per CommonMark`() {
        val res = MarkdownProcessor.process("**Bold1** and __Bold2__", cursorPosition = 0)
        assertNotNull(res)
        assertEquals("Bold1 and Bold2", res.cleanText)
        assertEquals(2, res.newSpans.count { it.style == MarkupStyle.Bold })
        assertEquals(0, res.newSpans.count { it.style == MarkupStyle.Underline })
    }

    @Test
    fun `parses underline via u html tags including nested formatting and ignores empty or unclosed tags`() {
        val withInnerBold = MarkdownProcessor.process("<U>**Hello**</U>", cursorPosition = 16)
        assertNotNull(withInnerBold)
        assertEquals("Hello", withInnerBold.cleanText)
        assertEquals(1, withInnerBold.newSpans.count { it.style == MarkupStyle.Underline && it.start == 0 && it.end == 5 })
        assertEquals(1, withInnerBold.newSpans.count { it.style == MarkupStyle.Bold && it.start == 0 && it.end == 5 })
        assertEquals(true, MarkupStyle.Underline in withInnerBold.explicitlyClosedStyles)

        assertNull(MarkdownProcessor.process("<u>not closed", cursorPosition = 0))
        assertNull(MarkdownProcessor.process("<u></u>", cursorPosition = 0))
    }

    @Test
    fun `parses highlight, strikethrough, and ignores single tilde`() {
        val res = MarkdownProcessor.process("==Highlight== and ~~Strike~~ and ~10 ~20", cursorPosition = 0)
        assertNotNull(res)
        assertEquals("Highlight and Strike and ~10 ~20", res.cleanText)
        assertEquals(1, res.newSpans.count { it.style == MarkupStyle.Highlight && it.start == 0 && it.end == 9 })
        assertEquals(1, res.newSpans.count { it.style == MarkupStyle.Strikethrough && it.start == 14 && it.end == 20 })
    }

    @Test
    fun `inline code protects bold, underline, and mentions from parsing`() {
        val res = MarkdownProcessor.process(
            "`**not bold** and <u>not u</u> and @alice`",
            cursorPosition = 0,
            triggerConfigs = listOf(TriggerConfig("@", "user")),
        )
        assertNotNull(res)
        assertEquals("**not bold** and <u>not u</u> and @alice", res.cleanText)
        assertEquals(1, res.newSpans.size)
        assertEquals(MarkupStyle.InlineCode, res.newSpans.first().style)
    }

    @Test
    fun `multi-backtick inline code strips outer backticks and inner boundary spaces`() {
        val res = MarkdownProcessor.process("`` `code` ``", cursorPosition = 0)
        assertNotNull(res)
        assertEquals("`code`", res.cleanText)
        assertEquals(1, res.newSpans.size)
        assertEquals(MarkupStyle.InlineCode, res.newSpans.first().style)
        assertEquals(0, res.newSpans.first().start)
        assertEquals(6, res.newSpans.first().end)
    }

    @Test
    fun `backslash escapes prevent formatting while preserving literal backslash`() {
        assertNull(MarkdownProcessor.process("""\*not italic\* and \[not link\](example)""", cursorPosition = 0))

        val withUrl = MarkdownProcessor.process("""\[not link\](https://a.com)""", cursorPosition = 0)
        assertNotNull(withUrl)
        assertEquals("""\[not link\](https://a.com)""", withUrl.cleanText)
        assertEquals(MarkupStyle.Link("https://a.com"), withUrl.newSpans.single().style)
        assertEquals(13, withUrl.newSpans.single().start)
    }

    @Test
    fun `links preserve underscores in url, strip title, unwrap angle brackets, and protect badges`() {
        val underscoreUrl = MarkdownProcessor.process("""[doc](https://a.com/foo_bar_baz "Title")""", cursorPosition = 0)
        assertNotNull(underscoreUrl)
        assertEquals("doc", underscoreUrl.cleanText)
        assertEquals(MarkupStyle.Link("https://a.com/foo_bar_baz"), underscoreUrl.newSpans.single().style)

        val angleUrl = MarkdownProcessor.process("[space](<https://a.com/foo bar>)", cursorPosition = 0)
        assertNotNull(angleUrl)
        assertEquals("space", angleUrl.cleanText)
        assertEquals(MarkupStyle.Link("https://a.com/foo bar"), angleUrl.newSpans.single().style)

        assertNull(MarkdownProcessor.process("[](https://a.com)", cursorPosition = 0))

        val badge = MarkdownProcessor.process("[![badge](https://img.png)](https://a.com)", cursorPosition = 0)
        assertNotNull(badge)
        assertEquals("[![badge](https://img.png)](https://a.com)", badge.cleanText)
        assertEquals(true, badge.newSpans.single().style is MarkupStyle.Passthrough)
    }

    @Test
    fun `gfm autolinks convert bare http and https urls while ignoring emails`() {
        val res = MarkdownProcessor.process("Visit https://example.com or email user@example.com", cursorPosition = 0)
        assertNotNull(res)
        assertEquals("Visit https://example.com or email user@example.com", res.cleanText)
        val link = res.newSpans.single()
        assertEquals(MarkupStyle.Link("https://example.com"), link.style)
        assertEquals(6, link.start)
        assertEquals(25, link.end)
    }

    @Test
    fun `disables indented code blocks and setext headings`() {
        assertNull(MarkdownProcessor.process("    four spaces not code", cursorPosition = 0))
        val hr = MarkdownProcessor.process("Title\n---", cursorPosition = 0)
        assertNotNull(hr)
        assertEquals("Title\n---", hr.cleanText)
        assertEquals(0, hr.newSpans.count { it.style == MarkupStyle.H2 })
        assertEquals(true, hr.newSpans.any { it.style is MarkupStyle.Passthrough })
    }

    @Test
    fun `empty atx heading stays literal until text is entered`() {
        assertNull(MarkdownProcessor.process("# ", cursorPosition = 0))
        val withText = MarkdownProcessor.process("# H", cursorPosition = 0)
        assertNotNull(withText)
        assertEquals("H", withText.cleanText)
        assertEquals(MarkupStyle.H1, withText.newSpans.single().style)
    }

    @Test
    fun `blockquotes require space after gt and suppress nested headings or lists`() {
        assertNull(MarkdownProcessor.process(">5 is not a quote", cursorPosition = 0))

        val multi = MarkdownProcessor.process("> line 1\n> # heading\n> - bullet", cursorPosition = 0)
        assertNotNull(multi)
        assertEquals("> line 1\n> # heading\n> - bullet", multi.cleanText)
        assertEquals(3, multi.newSpans.count { it.style == MarkupStyle.Blockquote })
        assertEquals(0, multi.newSpans.count { it.style == MarkupStyle.H1 })
        assertEquals(0, multi.newSpans.count { it.style == MarkupStyle.BulletList })
    }

    @Test
    fun `lists, checkboxes, nbsp, unicode bullets, and paren ordered lists adhere to invariants`() {
        val text = "•\u00A0Unicode\n  - [x] Done\n    continued\n1) Paren ignored\n1. Dot ordered"
        val res = MarkdownProcessor.process(text, cursorPosition = 0)
        assertNotNull(res)
        assertEquals(text, res.cleanText)
        assertEquals(1, res.newSpans.count { it.style == MarkupStyle.BulletList && it.start == 0 && it.end == 9 })
        assertEquals(1, res.newSpans.count { it.style == MarkupStyle.CheckboxChecked && it.start == 12 && it.end == 22 })
        assertEquals(1, res.newSpans.count { it.style == MarkupStyle.OrderedList && it.start == 54 })
        assertEquals(1, res.newSpans.count { it.style == MarkupStyle.OrderedList })
    }

    @Test
    fun `deeply indented root list items and deferred live-typing emphasis markers behave accurately`() {
        val deepList = MarkdownProcessor.process("    1. Subitem", cursorPosition = 0)
        assertNotNull(deepList)
        assertEquals(MarkupStyle.OrderedList, deepList.newSpans.single().style)

        assertNull(MarkdownProcessor.process("**b*", cursorPosition = 4))
    }

    @Test
    fun `fenced code blocks and gfm tables at eof parse as passthrough`() {
        val doc = "```\n\n```\n\n| A | B |\n| --- | --- |\n| 1 | 2 |"
        val res = MarkdownProcessor.process(doc, cursorPosition = 0)
        assertNotNull(res)
        assertEquals(2, res.newSpans.count { it.style is MarkupStyle.Passthrough })
    }

    @Test
    fun `mentions and bare triggers work alongside bold, brackets, and spaces in id`() {
        val triggers = listOf(
            TriggerConfig("@", "user"),
            TriggerConfig("#", "tag"),
            TriggerConfig("{", "var", endTrigger = "}"),
            TriggerConfig("{{", "var", endTrigger = "}}"),
        )
        val doc = "**@Alice** and [foo {var}](var:1) and [@John](user:id with space) and {{dyn}} #bug"
        val res = MarkdownProcessor.process(doc, cursorPosition = 0, triggerConfigs = triggers)
        assertNotNull(res)
        assertEquals("@Alice and foo {var} and @John and {{dyn}} #bug", res.cleanText)
        val mentions = res.newSpans.mapNotNull { it.style as? MarkupStyle.Mention }
        assertEquals(true, mentions.any { it.scheme == "user" && it.id == "Alice" })
        assertEquals(true, mentions.any { it.scheme == "var" && it.id == "1" && it.display == "foo {var}" })
        assertEquals(true, mentions.any { it.scheme == "user" && it.id == "id with space" })
        assertEquals(true, mentions.any { it.scheme == "var" && it.id == "dyn" && it.display == "{{dyn}}" })
        assertEquals(true, mentions.any { it.scheme == "tag" && it.id == "bug" })
    }

    @Test
    fun `utf16 emoji surrogate pairs align span and cursor offsets`() {
        val res = MarkdownProcessor.process("👋 **bold**", cursorPosition = 11)
        assertNotNull(res)
        assertEquals("👋 bold", res.cleanText)
        assertEquals(7, res.newCursorPosition)
        val bold = res.newSpans.single()
        assertEquals(3, bold.start)
        assertEquals(7, bold.end)
    }

    @Test
    fun `DeletionMapper matches linear mapping across boundaries`() {
        val deletions = listOf(0..1, 5..7, 12..12, 20..24)
        val mapper = MarkdownProcessor.DeletionMapper(deletions)
        val cleanLen = 30
        fun linearMap(rawOffset: Int): Int {
            var removed = 0
            for (del in deletions) {
                val start = del.first
                val endExcl = del.last + 1
                if (rawOffset <= start) break
                if (rawOffset < endExcl) return (start - removed).coerceIn(0, cleanLen)
                removed += endExcl - start
            }
            return (rawOffset - removed).coerceIn(0, cleanLen)
        }
        for (offset in 0..40) {
            assertEquals(linearMap(offset), mapper.map(offset, cleanLen), "Mismatch at offset $offset")
        }
    }

    @Test
    fun `VisualOffsetIndex matches linear toVisual at every offset`() {
        val text = "# Heading\n> Quote\n- [ ] Task\n- [x] Done\n@alice"
        val res = MarkdownProcessor.process(text, 0, listOf(TriggerConfig("@", "user")))!!
        val edits = VisualTransform.buildEdits(res.cleanText, res.newSpans)
        val index = VisualTransform.VisualOffsetIndex(edits)
        for (offset in 0..res.cleanText.length) {
            assertEquals(
                VisualTransform.toVisual(offset, edits),
                index.toVisual(offset),
                "Mismatch at offset $offset",
            )
        }
    }

    @Test
    fun `normalizeMarkdownInput returns same instance when clean and normalizes nbsp and bullets`() {
        val clean = "hello world\n- item"
        assertEquals(true, normalizeMarkdownInput(clean) === clean)
        assertEquals("- item\nhello world ", normalizeMarkdownInput("• item\nhello world\u00A0"))
    }

    @Test
    fun `repeated unclosed triggers do not produce bogus mentions while headings and closed triggers still work`() {
        val triggers = listOf(
            TriggerConfig("@", "user"),
            TriggerConfig("#", "tag"),
            TriggerConfig("{", "var", endTrigger = "}"),
            TriggerConfig("{{", "var", endTrigger = "}}"),
        )
        val doc = "#normaltag ##unusualtag ###three ######six @@bob ## Heading 2 {{dyn}}"
        val res = MarkdownProcessor.process(doc, cursorPosition = doc.length, triggerConfigs = triggers)
        assertNotNull(res)
        val mentions = res.newSpans.mapNotNull { it.style as? MarkupStyle.Mention }
        assertEquals(2, mentions.size)
        assertEquals(true, mentions.any { it.scheme == "tag" && it.id == "normaltag" })
        assertEquals(true, mentions.any { it.scheme == "var" && it.id == "dyn" && it.display == "{{dyn}}" })

        val headingDoc = "## Heading 2"
        val headingRes = MarkdownProcessor.process(headingDoc, cursorPosition = 0, triggerConfigs = triggers)
        assertNotNull(headingRes)
        assertEquals("Heading 2", headingRes.cleanText)
        assertEquals(true, headingRes.newSpans.any { it.style == MarkupStyle.H2 })
        assertEquals(true, headingRes.newSpans.none { it.style is MarkupStyle.Mention })
    }
}