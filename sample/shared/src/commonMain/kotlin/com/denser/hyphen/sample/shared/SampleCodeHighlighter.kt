package com.denser.hyphen.sample.shared

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import com.denser.hyphen.ui.code.CodeHighlight
import com.denser.hyphen.ui.code.CodeHighlighter
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.BoldHighlight
import dev.snipme.highlights.model.ColorHighlight
import dev.snipme.highlights.model.SyntaxLanguage
import dev.snipme.highlights.model.SyntaxThemes

enum class SampleHighlightTheme {
    Atom,
    Darcula,
    Monokai,
    Pastel,
}

internal object SampleCodeHighlighter {

    val supportedLanguages: List<String> = listOf("plain") + SyntaxLanguage.entries
        .filter { it != SyntaxLanguage.DEFAULT }
        .map { it.name.lowercase() }

    private val cache = mutableMapOf<Pair<SampleHighlightTheme, Boolean>, CodeHighlighter>()

    fun forTheme(theme: SampleHighlightTheme, dark: Boolean): CodeHighlighter =
        cache.getOrPut(theme to dark) { create(theme, dark) }

    private fun create(theme: SampleHighlightTheme, dark: Boolean): CodeHighlighter {
        val syntaxTheme = when (theme) {
            SampleHighlightTheme.Atom -> SyntaxThemes.atom(darkMode = dark)
            SampleHighlightTheme.Darcula -> SyntaxThemes.darcula(darkMode = dark)
            SampleHighlightTheme.Monokai -> SyntaxThemes.monokai(darkMode = dark)
            SampleHighlightTheme.Pastel -> SyntaxThemes.pastel(darkMode = dark)
        }
        return CodeHighlighter { code, language ->
            if (code.isEmpty()) return@CodeHighlighter emptyList()
            val syntaxLanguage = mapLanguage(language) ?: return@CodeHighlighter emptyList()
            val highlights = Highlights.Builder()
                .code(code)
                .theme(syntaxTheme)
                .language(syntaxLanguage)
                .build()
                .getHighlights()
            val result = ArrayList<CodeHighlight>(highlights.size)
            for (h in highlights) {
                val start = h.location.start
                val end = h.location.end
                if (start >= end) continue
                when (h) {
                    is ColorHighlight -> result += CodeHighlight(
                        start = start,
                        end = end,
                        style = SpanStyle(color = Color(h.rgb or 0xFF000000.toInt())),
                    )
                    is BoldHighlight -> result += CodeHighlight(
                        start = start,
                        end = end,
                        style = SpanStyle(fontWeight = FontWeight.Bold),
                    )
                }
            }
            result
        }
    }

    private fun mapLanguage(name: String): SyntaxLanguage? = when (name.trim().lowercase()) {
        "kotlin", "kt" -> SyntaxLanguage.KOTLIN
        "java" -> SyntaxLanguage.JAVA
        "python", "py" -> SyntaxLanguage.PYTHON
        "javascript", "js" -> SyntaxLanguage.JAVASCRIPT
        "typescript", "ts" -> SyntaxLanguage.TYPESCRIPT
        "c" -> SyntaxLanguage.C
        "cpp", "c++" -> SyntaxLanguage.CPP
        "csharp", "c#", "cs" -> SyntaxLanguage.CSHARP
        "go", "golang" -> SyntaxLanguage.GO
        "rust", "rs" -> SyntaxLanguage.RUST
        "swift" -> SyntaxLanguage.SWIFT
        "dart" -> SyntaxLanguage.DART
        "bash", "sh", "shell", "zsh" -> SyntaxLanguage.SHELL
        "ruby", "rb" -> SyntaxLanguage.RUBY
        "php" -> SyntaxLanguage.PHP
        "perl", "pl" -> SyntaxLanguage.PERL
        "coffeescript" -> SyntaxLanguage.COFFEESCRIPT
        else -> null
    }
}
