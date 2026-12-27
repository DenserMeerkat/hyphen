package com.denser.hyphen.markdown

import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.model.MarkupStyleRange
import kotlin.test.assertEquals
import kotlin.test.Test

class MarkdownSerializerTest {

    @Test
    fun `serialize handles overlapping styles perfectly without tangling tags`() {
        val text = "Overlap"
        val spans = listOf(
            MarkupStyleRange(MarkupStyle.Bold, 0, 7),
            MarkupStyleRange(MarkupStyle.Italic, 0, 7)
        )

        val result = MarkdownSerializer.serialize(text, spans)

        // Verifies the `.thenBy { it.isClosing }` sorting logic works correctly
        assertEquals("***Overlap***", result)
    }

    @Test
    fun `serialize adds heading prefixes correctly without closing tags`() {
        val text = "Heading 1\nSubheading"
        val spans = listOf(
            MarkupStyleRange(MarkupStyle.H1, 0, 9),
            MarkupStyleRange(MarkupStyle.H3, 10, 20)
        )

        val result = MarkdownSerializer.serialize(text, spans)

        // Headings only have start symbols, no end symbols
        assertEquals("# Heading 1\n### Subheading", result)
    }

    @Test
    fun `serialize ignores list block styles because they remain in text buffer`() {
        val text = "- [x] Finished Task\n- Bullet"
        val spans = listOf(
            MarkupStyleRange(MarkupStyle.CheckboxChecked, 0, 19),
            MarkupStyleRange(MarkupStyle.BulletList, 20, 28)
        )

        val result = MarkdownSerializer.serialize(text, spans)

        // The serializer should NOT add extra prefixes for these block styles
        // because the Hyphen state engine preserves them in the raw text string.
        assertEquals("- [x] Finished Task\n- Bullet", result)
    }

    @Test
    fun `substring serialize safely truncates a span cut in half`() {
        // "This is a sentence"
        // Let's say "is a sentence" (5 to 18) is Bold.
        val text = "This is a sentence"
        val spans = listOf(MarkupStyleRange(MarkupStyle.Bold, 5, 18))

        // If the user only selects/copies "is a" (indices 5 to 9)
        val result = MarkdownSerializer.serialize(text, spans, start = 5, end = 9)

        // The span should shrink to fit the substring boundary, closing safely.
        assertEquals("**is a**", result)
    }

    @Test
    fun `substring serialize drops spans completely outside the selection`() {
        val text = "Bold and Italic"
        val spans = listOf(
            MarkupStyleRange(MarkupStyle.Bold, 0, 4),   // "Bold"
            MarkupStyleRange(MarkupStyle.Italic, 9, 15) // "Italic"
        )

        // Select only the word "Italic"
        val result = MarkdownSerializer.serialize(text, spans, start = 9, end = 15)

        // The bold span should be entirely stripped out
        assertEquals("*Italic*", result)
    }

    @Test
    fun `substring serialize handles negative and out of bounds indices safely`() {
        val text = "Text"
        val spans = listOf(MarkupStyleRange(MarkupStyle.Bold, 0, 4))

        // Attempt to copy from -10 to +100
        val result = MarkdownSerializer.serialize(text, spans, start = -10, end = 100)

        // coerceIn should catch this and process the full valid string
        assertEquals("**Text**", result)
    }

    @Test
    fun `substring serialize returns empty string if start is greater than or equal to end`() {
        val text = "Text"
        val spans = listOf(MarkupStyleRange(MarkupStyle.Bold, 0, 4))

        val reversedBoundsResult = MarkdownSerializer.serialize(text, spans, start = 4, end = 2)
        val identicalBoundsResult = MarkdownSerializer.serialize(text, spans, start = 2, end = 2)

        assertEquals("", reversedBoundsResult)
        assertEquals("", identicalBoundsResult)
    }

    @Test
    fun `serialize combines block prefix preservation and inline wrapping flawlessly`() {
        // The buffer contains the bullet prefix AND the bold text
        val text = "- [ ] Buy Milk"
        val spans = listOf(
            MarkupStyleRange(MarkupStyle.CheckboxUnchecked, 0, 14),
            MarkupStyleRange(MarkupStyle.Bold, 10, 14) // "Milk" is bold
        )

        val result = MarkdownSerializer.serialize(text, spans)

        assertEquals("- [ ] Buy **Milk**", result)
    }

    @Test
    fun `serialize handles nested bold italic and underline correctly`() {
        val text = "nestedformatting"
        val spans = listOf(
            MarkupStyleRange(MarkupStyle.Bold, 0, 16),
            MarkupStyleRange(MarkupStyle.Italic, 0, 16),
            MarkupStyleRange(MarkupStyle.Underline, 0, 16)
        )

        val result = MarkdownSerializer.serialize(text, spans)
        assertEquals("***<u>nestedformatting</u>***", result)
    }

    @Test
    fun `serialize handles multi-backtick inline code, bare autolinks, and space-in-id mentions`() {
        val codeText = "`foo`"
        val codeResult = MarkdownSerializer.serialize(codeText, listOf(MarkupStyleRange(MarkupStyle.InlineCode, 0, codeText.length)))
        assertEquals("`` `foo` ``", codeResult)

        val urlText = "https://example.com"
        val urlResult = MarkdownSerializer.serialize(urlText, listOf(MarkupStyleRange(MarkupStyle.Link(urlText), 0, urlText.length)))
        assertEquals("https://example.com", urlResult)

        val mentionText = "@John"
        val mentionResult = MarkdownSerializer.serialize(
            mentionText,
            listOf(MarkupStyleRange(MarkupStyle.Mention(id = "id with space", display = "@John", scheme = "user"), 0, mentionText.length)),
        )
        assertEquals("[@John](<user:id with space>)", mentionResult)
    }

    @Test
    fun `forward-pass serializer handles adjacent spans, nested code, and passthrough blocks cleanly`() {
        val text = "BoldItalic and code\n```kt\nval x = 1\n```\nend"
        val fence = "```kt\nval x = 1\n```"
        val fenceStart = text.indexOf(fence)
        val spans = listOf(
            MarkupStyleRange(MarkupStyle.Bold, 0, 4),
            MarkupStyleRange(MarkupStyle.Italic, 4, 10),
            MarkupStyleRange(MarkupStyle.Bold, 15, 19),
            MarkupStyleRange(MarkupStyle.InlineCode, 15, 19),
            MarkupStyleRange(MarkupStyle.Passthrough(fence), fenceStart, fenceStart + fence.length),
            MarkupStyleRange(MarkupStyle.Strikethrough, text.length - 3, text.length),
        )
        assertEquals(
            "**Bold***Italic* and **`code`**\n```kt\nval x = 1\n```\n~~end~~",
            MarkdownSerializer.serialize(text, spans),
        )
    }
}