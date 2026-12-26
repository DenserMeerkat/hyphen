package com.denser.hyphen.ui.code

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle

/**
 * A single syntax-highlight token span produced by a [CodeHighlighter].
 *
 * Offsets are relative to the `code` string passed to [CodeHighlighter.highlight] (the code body
 * excluding opening/closing fence lines). Out-of-bounds or empty ranges are clamped and skipped.
 */
@Immutable
data class CodeHighlight(
    val start: Int,
    val end: Int,
    val style: SpanStyle,
)

/**
 * Pluggable, library-agnostic syntax highlighter for fenced code blocks.
 *
 * Results are cached per `(language, code)` inside the output transformation and applied strictly
 * to the code body so opening/closing fence hiding and reveal colors remain unaffected.
 * Inline code spans are not highlighted because they carry no language identifier.
 */
fun interface CodeHighlighter {
    fun highlight(code: String, language: String): List<CodeHighlight>
}

/** Converts an [AnnotatedString]'s `spanStyles` into [CodeHighlight] entries. */
fun AnnotatedString.toCodeHighlights(): List<CodeHighlight> =
    spanStyles.map { CodeHighlight(it.start, it.end, it.item) }
