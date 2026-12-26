package com.denser.hyphen.ui.style

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CheckboxColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.denser.hyphen.ui.code.CodeHighlighter

@DslMarker
annotation class HyphenStylesDsl

/**
 * Rounded background pill drawn behind inline spans (highlight, inline code, mentions).
 *
 * When a pill is configured on a style group, any `background` on the accompanying [SpanStyle]
 * is cleared so the rectangular text highlight does not draw over the rounded pill.
 *
 * @property backgroundColor Fill color of the rounded pill.
 * @property cornerRadius Corner radius in text units.
 * @property horizontalPadding Extra horizontal outset beyond the span glyphs.
 * @property verticalPadding Extra vertical outset beyond the line box.
 */
@Immutable
data class PillStyle(
    val backgroundColor: Color,
    val cornerRadius: TextUnit = 4.sp,
    val horizontalPadding: TextUnit = 1.5.sp,
    val verticalPadding: TextUnit = 1.sp,
)

/**
 * Visual style for unordered (bullet) list items.
 *
 * @property prefixStyle [SpanStyle] applied to the marker (e.g. `- ` or `• `).
 * @property contentStyle [SpanStyle] applied to the text after the marker.
 * @property marker Optional 1:1 visual replacement character for `-` / `*`. Defaults to `'•'`;
 *   pass `null` to display raw `-` / `*`. Stored Markdown remains standard `- ` / `* `. Avoid lone UTF-16 surrogates.
 */
@Immutable
data class BulletListStyle(
    val prefixStyle: SpanStyle? = null,
    val contentStyle: SpanStyle? = null,
    val marker: Char? = '•',
)

/**
 * Visual style for ordered (numbered) list items.
 *
 * @property prefixStyle [SpanStyle] applied to the marker (e.g. `1. `).
 * @property contentStyle [SpanStyle] applied to the text after the marker.
 */
@Immutable
data class OrderedListStyle(
    val prefixStyle: SpanStyle? = null,
    val contentStyle: SpanStyle? = null,
)

/**
 * Visual configuration for task list checkboxes and their label text.
 *
 * @property checkedText Label text style for checked items, or `null` to leave unstyled.
 * @property uncheckedText Label text style for unchecked items, or `null` to leave unstyled.
 * @property colors Optional Material 3 [CheckboxColors] override for the default checkbox widget.
 * @property scale Scale multiplier applied to the checkbox widget relative to the editor font size.
 * @property content Optional custom composable replacing the default Material 3 checkbox inside
 *   the scroll-safe tap target.
 */
@Immutable
data class CheckboxStyle(
    val checkedText: SpanStyle? = SpanStyle(textDecoration = TextDecoration.LineThrough),
    val uncheckedText: SpanStyle? = null,
    val colors: CheckboxColors? = null,
    val scale: Float = 0.85f,
    val content: (@Composable (checked: Boolean, enabled: Boolean) -> Unit)? = null,
)

/**
 * Visual styles for inline Markdown formatting.
 *
 * @property bold Applied to [com.denser.hyphen.model.MarkupStyle.Bold] spans.
 * @property italic Applied to [com.denser.hyphen.model.MarkupStyle.Italic] spans.
 * @property underline Applied to [com.denser.hyphen.model.MarkupStyle.Underline] spans.
 * @property strikethrough Applied to [com.denser.hyphen.model.MarkupStyle.Strikethrough] spans.
 * @property highlight Applied to [com.denser.hyphen.model.MarkupStyle.Highlight] spans.
 * @property highlightPill Optional rounded pill drawn behind highlights; overrides [highlight]'s background.
 */
@Immutable
data class InlineStyles(
    val bold: SpanStyle = SpanStyle(fontWeight = FontWeight.Bold),
    val italic: SpanStyle = SpanStyle(fontStyle = FontStyle.Italic),
    val underline: SpanStyle = SpanStyle(textDecoration = TextDecoration.Underline),
    val strikethrough: SpanStyle = SpanStyle(textDecoration = TextDecoration.LineThrough),
    val highlight: SpanStyle = SpanStyle(),
    val highlightPill: PillStyle? = null,
)

/**
 * Visual styles for ATX headings (`H1`–`H6`). Defaults use relative `em` sizes so headings
 * scale proportionally with the editor's base `textStyle.fontSize`.
 */
@Immutable
data class HeadingStyles(
    val h1: SpanStyle = SpanStyle(fontSize = 1.4.em, fontWeight = FontWeight.Bold),
    val h2: SpanStyle = SpanStyle(fontSize = 1.27.em, fontWeight = FontWeight.Bold),
    val h3: SpanStyle = SpanStyle(fontSize = 1.13.em, fontWeight = FontWeight.Bold),
    val h4: SpanStyle = SpanStyle(fontSize = 1.0.em, fontWeight = FontWeight.Bold),
    val h5: SpanStyle = SpanStyle(fontSize = 1.0.em, fontWeight = FontWeight.Bold),
    val h6: SpanStyle = SpanStyle(fontSize = 1.0.em, fontWeight = FontWeight.Bold),
)

/**
 * Appearance tokens for code block header/footer chips ([com.denser.hyphen.ui.code.CodeLanguagePicker]
 * and [com.denser.hyphen.ui.code.CodeCopyButton]).
 *
 * Leave color properties as [Color.Unspecified] to inherit from Material 3's
 * `surfaceContainerHigh` and [CodeStyles.fenceMarkerColor].
 */
@Immutable
data class CodeChipStyle(
    val shape: Shape = RoundedCornerShape(4.dp),
    val backgroundColor: Color = Color.Unspecified,
    val borderColor: Color = Color.Unspecified,
    val borderWidth: Dp = 0.5.dp,
    val contentColor: Color = Color.Unspecified,
    val fontSize: TextUnit = 11.sp,
    val horizontalPadding: Dp = 6.dp,
    val verticalPadding: Dp = 2.dp,
)

/**
 * Visual and feature configuration for inline code spans and fenced code blocks.
 *
 * @property inlineStyle Applied to [com.denser.hyphen.model.MarkupStyle.InlineCode] spans.
 * @property inlinePill Optional rounded pill drawn behind inline code; overrides [inlineStyle]'s background.
 * @property blockStyle Base [SpanStyle] applied across fenced code blocks.
 * @property blockBackground Rounded card fill drawn behind fenced code blocks in multiline mode;
 *   set to [Color.Transparent] to disable the card background.
 * @property blockCornerRadius Corner radius of the fenced code card.
 * @property fenceMarkerColor Color used for revealed opening/closing fence lines (```` ```lang ```` / ```` ``` ````)
 *   and as the fallback content color for default header/footer chips.
 * @property showLanguagePicker Shows the default end-edge language picker and enables hiding closed fence
 *   markers at rest (revealing each line individually when the cursor or selection touches it).
 * @property showCopyButton Shows the default footer `Copy` button on closed code fences with non-empty bodies.
 * @property languages Languages offered in the default language picker dropdown.
 * @property chipStyle Styling tokens applied to the default language picker and copy button chips.
 * @property highlighter Optional pluggable [CodeHighlighter] applied strictly to fenced code block bodies
 *   and cached per `(language, code)` inside the output transformation.
 */
@Immutable
data class CodeStyles(
    val inlineStyle: SpanStyle = SpanStyle(fontFamily = FontFamily.Monospace),
    val inlinePill: PillStyle? = null,
    val blockStyle: SpanStyle = SpanStyle(fontFamily = FontFamily.Monospace),
    val blockBackground: Color = Color.Transparent,
    val blockCornerRadius: TextUnit = 8.sp,
    val fenceMarkerColor: Color = Color.Gray,
    val showLanguagePicker: Boolean = true,
    val showCopyButton: Boolean = true,
    val languages: List<String> = HyphenStyleConfig.DefaultCodeLanguages,
    val chipStyle: CodeChipStyle = CodeChipStyle(),
    val highlighter: CodeHighlighter? = null,
)

/**
 * Visual configuration for blockquotes.
 *
 * The vertical bar and optional background extend into the editor's `horizontalPadding` gutter
 * (mirrored in RTL) so they never overlap quote text.
 *
 * @property textStyle Applied to [com.denser.hyphen.model.MarkupStyle.Blockquote] text.
 * @property barColor Color of the vertical indicator bar.
 * @property barWidth Thickness of the vertical indicator bar.
 * @property barCornerRadius Corner radius of the vertical indicator bar.
 * @property backgroundColor Optional rounded highlight behind blockquote lines; set to [Color.Transparent] to disable.
 * @property cornerRadius Corner radius of the background highlight.
 */
@Immutable
data class BlockquoteStyle(
    val textStyle: SpanStyle = SpanStyle(),
    val barColor: Color = Color.Gray.copy(alpha = 0.4f),
    val barWidth: Dp = 4.dp,
    val barCornerRadius: Dp = 2.dp,
    val backgroundColor: Color = Color.Gray.copy(alpha = 0.08f),
    val cornerRadius: Dp = 4.dp,
)

/**
 * Visual configuration for bullet lists, ordered lists, and checklists.
 *
 * @property bullet Styling and optional visual marker override for unordered list items.
 * @property ordered Prefix/content styling for ordered list items.
 * @property checkbox Widget and label styling for task list checkboxes.
 */
@Immutable
data class ListStyles(
    val bullet: BulletListStyle = BulletListStyle(),
    val ordered: OrderedListStyle = OrderedListStyle(),
    val checkbox: CheckboxStyle = CheckboxStyle(),
)

/** Built-in stroke patterns for horizontal rules configured via [DividerStyle]. */
enum class DividerLineStyle {
    Solid,
    Dashed,
    Dotted,
}

/**
 * Visual configuration for horizontal rules (`---`, `***`, `___`).
 *
 * In multiline mode the raw marker text is transparent at rest and revealed in place of the rule
 * when the cursor or selection touches that line.
 *
 * @property color Stroke color of the drawn horizontal rule.
 * @property thickness Stroke thickness of the drawn horizontal rule.
 * @property revealedTextColor Text color of the raw marker when revealed.
 * @property lineStyle Built-in stroke pattern ([DividerLineStyle.Solid], [DividerLineStyle.Dashed], or [DividerLineStyle.Dotted]).
 * @property horizontalInset Margin applied to both left and right ends of the rule.
 * @property pathEffect Optional custom [PathEffect] overriding [lineStyle].
 */
@Immutable
data class DividerStyle(
    val color: Color = Color.Gray,
    val thickness: Dp = 2.dp,
    val revealedTextColor: Color = Color.Gray,
    val lineStyle: DividerLineStyle = DividerLineStyle.Solid,
    val horizontalInset: Dp = 0.dp,
    val pathEffect: PathEffect? = null,
)

/**
 * Visual styles for [com.denser.hyphen.model.MarkupStyle.Mention] spans.
 *
 * Scheme-specific lookups fall back to [default] and [defaultPill]. Explicitly mapping a scheme
 * to `null` in [pillsByScheme] disables the pill for that scheme even when [defaultPill] is set.
 *
 * @property default Fallback text style when a mention's scheme is absent from [byScheme].
 * @property defaultPill Fallback rounded pill when a mention's scheme is absent from [pillsByScheme].
 * @property byScheme Per-scheme text style overrides (e.g. `"user"`, `"tag"`, `"var"`).
 * @property pillsByScheme Per-scheme pill overrides (or `null` to suppress the pill for a scheme).
 */
@Immutable
data class MentionStyles(
    val default: SpanStyle = SpanStyle(fontWeight = FontWeight.Medium),
    val defaultPill: PillStyle? = null,
    val byScheme: Map<String, SpanStyle> = emptyMap(),
    val pillsByScheme: Map<String, PillStyle?> = emptyMap(),
)

/**
 * Color palette used by [HyphenStyleConfig.fromColors], [HyphenStyleConfig.light],
 * [HyphenStyleConfig.dark], and [HyphenStyleConfig.system].
 */
@Immutable
data class HyphenThemeColors(
    val marker: Color,
    val link: Color,
    val mention: Color,
    val strikethrough: Color,
    val highlightPill: Color,
    val codeBackground: Color,
    val blockquoteText: Color,
    val divider: Color,
    val heading: Color,
    val blockquoteBar: Color = Color.Gray.copy(alpha = 0.4f),
    val blockquoteBackground: Color = Color.Gray.copy(alpha = 0.08f),
) {
    companion object {
        /** Default light-mode palette. */
        val Light = HyphenThemeColors(
            marker = Color(0xFF57606A),
            link = Color(0xFF0969DA),
            mention = Color(0xFF1976D2),
            strikethrough = Color(0xFF6E7781),
            highlightPill = Color(0x66FFEB3B),
            codeBackground = Color(0x33AFB8C1),
            blockquoteText = Color(0xFF59636E),
            divider = Color(0xFF57606A),
            heading = Color(0xFF1F2328),
        )

        /** Default dark-mode palette. */
        val Dark = HyphenThemeColors(
            marker = Color(0xFF7D8590),
            link = Color(0xFF2F81F7),
            mention = Color(0xFF58A6FF),
            strikethrough = Color(0xFF8B949E),
            highlightPill = Color(0x47F2CC60),
            codeBackground = Color(0x666E7681),
            blockquoteText = Color(0xFF8D96A0),
            divider = Color(0xFF7D8590),
            heading = Color(0xFFE6EDF3),
        )
    }
}

/**
 * Visual configuration for inline and block Markdown styles in Hyphen editors.
 *
 * Prefer [system], [light], [dark], or [fromColors] with the flat `@HyphenStylesDsl` builder:
 *
 * ```kotlin
 * HyphenBasicTextEditor(
 *     state = state,
 *     styleConfig = HyphenStyleConfig.system {
 *         code = code.copy(showLanguagePicker = true, highlighter = myHighlighter)
 *         indentSpaces = 4
 *         link = SpanStyle(color = Color(0xFF0969DA), textDecoration = TextDecoration.Underline)
 *     },
 * )
 * ```
 *
 * @property inline Inline text styles (bold, italic, underline, strikethrough, highlight).
 * @property headings Styles for `H1`–`H6`.
 * @property code Inline code and fenced code block styling, chrome flags, and [CodeHighlighter].
 * @property blockquote Blockquote text, bar, and optional background highlight.
 * @property lists Bullet/ordered list and checkbox label styling.
 * @property divider Horizontal rule styling.
 * @property link Applied to [com.denser.hyphen.model.MarkupStyle.Link] spans.
 * @property mentions Default and per-scheme mention text and pill styling.
 * @property indentSpaces Number of spaces inserted/removed per `Tab` / `Shift+Tab` indent step on any line.
 */
@Immutable
data class HyphenStyleConfig(
    val inline: InlineStyles = InlineStyles(),
    val headings: HeadingStyles = HeadingStyles(),
    val code: CodeStyles = CodeStyles(),
    val blockquote: BlockquoteStyle = BlockquoteStyle(),
    val lists: ListStyles = ListStyles(),
    val divider: DividerStyle = DividerStyle(),
    val link: SpanStyle = SpanStyle(textDecoration = TextDecoration.Underline),
    val mentions: MentionStyles = MentionStyles(),
    val indentSpaces: Int = 2,
) {
    companion object {
        /** Default language list shown in [com.denser.hyphen.ui.code.CodeLanguagePicker]. */
        val DefaultCodeLanguages: List<String> = listOf(
            "plain", "kotlin", "java", "python", "javascript", "typescript",
            "json", "yaml", "xml", "html", "css", "sql", "bash", "markdown",
            "go", "rust", "c", "cpp", "swift",
        )

        /** Builds a [HyphenStyleConfig] from [colors], applying optional DSL [overrides]. */
        fun fromColors(
            colors: HyphenThemeColors,
            overrides: (HyphenStyleConfigBuilder.() -> Unit)? = null,
        ): HyphenStyleConfig {
            fun heading(size: TextUnit) = SpanStyle(fontSize = size, fontWeight = FontWeight.Bold, color = colors.heading)
            val base = HyphenStyleConfig(
                inline = InlineStyles(
                    strikethrough = SpanStyle(color = colors.strikethrough, textDecoration = TextDecoration.LineThrough),
                    highlightPill = PillStyle(backgroundColor = colors.highlightPill),
                ),
                headings = HeadingStyles(
                    h1 = heading(1.4.em),
                    h2 = heading(1.27.em),
                    h3 = heading(1.13.em),
                    h4 = heading(1.0.em),
                    h5 = heading(1.0.em),
                    h6 = heading(1.0.em),
                ),
                code = CodeStyles(
                    inlinePill = PillStyle(backgroundColor = colors.codeBackground),
                    blockBackground = colors.codeBackground,
                    fenceMarkerColor = colors.marker,
                ),
                blockquote = BlockquoteStyle(
                    textStyle = SpanStyle(color = colors.blockquoteText),
                    barColor = colors.blockquoteBar,
                    backgroundColor = colors.blockquoteBackground,
                ),
                lists = ListStyles(
                    checkbox = CheckboxStyle(
                        checkedText = SpanStyle(color = colors.strikethrough, textDecoration = TextDecoration.LineThrough),
                    ),
                ),
                divider = DividerStyle(color = colors.divider, revealedTextColor = colors.marker),
                link = SpanStyle(color = colors.link, textDecoration = TextDecoration.Underline),
                mentions = MentionStyles(
                    default = SpanStyle(color = colors.mention, fontWeight = FontWeight.Medium),
                ),
            )
            return if (overrides == null) base else HyphenStyleConfigBuilder(base).apply(overrides).build()
        }

        /** Returns the default light-mode [HyphenStyleConfig] with optional DSL [overrides]. */
        fun light(overrides: (HyphenStyleConfigBuilder.() -> Unit)? = null): HyphenStyleConfig =
            fromColors(HyphenThemeColors.Light, overrides)

        /** Returns the default dark-mode [HyphenStyleConfig] with optional DSL [overrides]. */
        fun dark(overrides: (HyphenStyleConfigBuilder.() -> Unit)? = null): HyphenStyleConfig =
            fromColors(HyphenThemeColors.Dark, overrides)

        /** Returns [dark] or [light] based on [isSystemInDarkTheme], with optional DSL [overrides]. */
        @Composable
        @ReadOnlyComposable
        fun system(overrides: (HyphenStyleConfigBuilder.() -> Unit)? = null): HyphenStyleConfig =
            if (isSystemInDarkTheme()) dark(overrides) else light(overrides)
    }
}

/** Flat `@HyphenStylesDsl` builder for overriding groups on a base [HyphenStyleConfig] via `copy(...)`. */
@HyphenStylesDsl
class HyphenStyleConfigBuilder internal constructor(base: HyphenStyleConfig) {
    var inline: InlineStyles = base.inline
    var headings: HeadingStyles = base.headings
    var code: CodeStyles = base.code
    var blockquote: BlockquoteStyle = base.blockquote
    var lists: ListStyles = base.lists
    var divider: DividerStyle = base.divider
    var link: SpanStyle = base.link
    var mentions: MentionStyles = base.mentions
    var indentSpaces: Int = base.indentSpaces

    internal fun build() = HyphenStyleConfig(
        inline, headings, code, blockquote, lists, divider, link, mentions, indentSpaces,
    )
}
