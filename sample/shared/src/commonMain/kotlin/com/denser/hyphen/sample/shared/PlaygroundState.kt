package com.denser.hyphen.sample.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.denser.hyphen.ui.style.DividerLineStyle
import com.denser.hyphen.ui.style.HyphenStyleConfig
import com.denser.hyphen.ui.style.PillStyle
import com.denser.hyphen.ui.style.HyphenStyleConfigBuilder

enum class EditorMode {
    BasicEditor,
    TextField,
}

enum class TextFieldVariant {
    Filled,
    Outlined,
}

enum class LeftToolWindow {
    StyleConfig,
    EditorConfig,
    StateInspector,
}

enum class BottomToolWindow {
    MarkdownOutput,
}

enum class AppLanguage {
    English,
    Arabic,
}

class PlaygroundState {

    var editorMode by mutableStateOf(EditorMode.BasicEditor)
    var textFieldVariant by mutableStateOf(TextFieldVariant.Filled)
    var currentLanguage by mutableStateOf(AppLanguage.English)

    var activeLeftTool by mutableStateOf<LeftToolWindow?>(LeftToolWindow.StyleConfig)
    var activeBottomTool by mutableStateOf<BottomToolWindow?>(BottomToolWindow.MarkdownOutput)
    var activeMobileTab by mutableStateOf<MobileTab>(MobileTab.Editor)

    var isRtl by mutableStateOf(false)
    var isReadOnly by mutableStateOf(false)
    var isEnabled by mutableStateOf(true)
    var showSuggestionsPopup by mutableStateOf(true)

    var fontSize by mutableStateOf(15f)
    var horizontalPadding by mutableStateOf(16f)
    var indentSpaces by mutableStateOf(4)

    var useCursorColorOverride by mutableStateOf(false)
    var cursorColor by mutableStateOf(Color(0xFF3B82F6))

    var showLabel by mutableStateOf(true)
    var labelText by mutableStateOf("Document Content")
    var useFloatingLabel by mutableStateOf(true)

    var showPlaceholder by mutableStateOf(true)
    var placeholderText by mutableStateOf("Start typing markdown...")

    var showSupportingText by mutableStateOf(false)
    var supportingText by mutableStateOf("Markdown formatting enabled")

    var isError by mutableStateOf(false)

    var useBoldColorOverride by mutableStateOf(false)
    var boldColor by mutableStateOf(Color(0xFF1E293B))

    var usePillBackgrounds by mutableStateOf(true)
    var useMentionPills by mutableStateOf(false)
    var highlightColor by mutableStateOf(Color(0xFFFDE047))
    var highlightAlpha by mutableStateOf(0.45f)
    var codeBgAlpha by mutableStateOf(0.20f)

    var showCodeLanguagePicker by mutableStateOf(true)
    var showCodeCopyButton by mutableStateOf(true)
    var showCodeLineCountFooter by mutableStateOf(false)
    var useSyntaxHighlighting by mutableStateOf(true)
    var highlightTheme by mutableStateOf(SampleHighlightTheme.Atom)

    var linkColor by mutableStateOf(Color(0xFF2563EB))
    var linkUnderline by mutableStateOf(true)

    var headingBold by mutableStateOf(true)
    var h1Size by mutableStateOf(26f)
    var h2Size by mutableStateOf(22f)
    var h3Size by mutableStateOf(18f)
    var h4Size by mutableStateOf(16f)
    var h5Size by mutableStateOf(14f)
    var h6Size by mutableStateOf(13f)

    var useBlockquoteTextColorOverride by mutableStateOf(false)
    var blockquoteTextColor by mutableStateOf(Color(0xFF64748B))
    var useBlockquoteBackground by mutableStateOf(true)
    var blockquoteBgColor by mutableStateOf(Color(0xFF94A3B8))
    var blockquoteBgAlpha by mutableStateOf(0.12f)
    var blockquoteBorderColor by mutableStateOf(Color(0xFF64748B))
    var blockquoteBorderAlpha by mutableStateOf(0.6f)
    var blockquoteBorderWidth by mutableStateOf(4f)
    var blockquoteCornerRadius by mutableStateOf(4f)

    var userMentionColor by mutableStateOf(Color(0xFF2563EB))
    var tagMentionColor by mutableStateOf(Color(0xFF16A34A))
    var varMentionColor by mutableStateOf(Color(0xFF9333EA))

    var bulletMarker by mutableStateOf<Char?>('•')
    var checkboxScale by mutableStateOf(0.85f)
    var useCustomCheckbox by mutableStateOf(false)
    var checkedStrikethrough by mutableStateOf(true)
    var checkedGrayOut by mutableStateOf(true)

    var dividerLineStyle by mutableStateOf(DividerLineStyle.Solid)
    var dividerThickness by mutableStateOf(2f)
    var dividerInset by mutableStateOf(0f)

    fun buildStyleConfig(dark: Boolean = false): HyphenStyleConfig {
        val overrides: HyphenStyleConfigBuilder.() -> Unit = {
        val hiColor = highlightColor.copy(alpha = highlightAlpha)
        inline = inline.copy(
            bold = if (useBoldColorOverride) SpanStyle(fontWeight = FontWeight.Bold, color = boldColor) else inline.bold,
            highlight = if (usePillBackgrounds) SpanStyle() else SpanStyle(background = hiColor),
            highlightPill = if (usePillBackgrounds) PillStyle(backgroundColor = hiColor) else null,
        )

        val codeBg = code.blockBackground.copy(alpha = codeBgAlpha)
        code = code.copy(
            inlineStyle = if (usePillBackgrounds) code.inlineStyle else code.inlineStyle.copy(background = codeBg),
            inlinePill = if (usePillBackgrounds) PillStyle(backgroundColor = codeBg) else null,
            blockBackground = codeBg,
            showLanguagePicker = showCodeLanguagePicker,
            showCopyButton = showCodeCopyButton,
            languages = if (useSyntaxHighlighting) SampleCodeHighlighter.supportedLanguages else HyphenStyleConfig.DefaultCodeLanguages,
            highlighter = if (useSyntaxHighlighting) SampleCodeHighlighter.forTheme(highlightTheme, dark) else null,
        )

        link = SpanStyle(
            color = linkColor,
            textDecoration = if (linkUnderline) TextDecoration.Underline else TextDecoration.None,
        )

        mentions = mentions.copy(
            byScheme = mapOf(
                "user" to SpanStyle(color = userMentionColor, fontWeight = FontWeight.SemiBold),
                "tag" to SpanStyle(color = tagMentionColor, fontWeight = FontWeight.SemiBold),
                "var" to SpanStyle(color = varMentionColor, fontWeight = FontWeight.Medium),
            ),
            pillsByScheme = if (useMentionPills) {
                mapOf(
                    "user" to PillStyle(backgroundColor = userMentionColor.copy(alpha = 0.14f), horizontalPadding = 2.sp),
                    "tag" to PillStyle(backgroundColor = tagMentionColor.copy(alpha = 0.14f), horizontalPadding = 2.sp),
                    "var" to PillStyle(backgroundColor = varMentionColor.copy(alpha = 0.14f), horizontalPadding = 2.sp),
                )
            } else {
                mapOf("user" to null, "tag" to null, "var" to null)
            },
        )

        val hWeight = if (headingBold) FontWeight.Bold else FontWeight.Normal
        val hSubWeight = if (headingBold) FontWeight.SemiBold else FontWeight.Normal
        headings = headings.copy(
            h1 = headings.h1.copy(fontSize = h1Size.sp, fontWeight = hWeight),
            h2 = headings.h2.copy(fontSize = h2Size.sp, fontWeight = hWeight),
            h3 = headings.h3.copy(fontSize = h3Size.sp, fontWeight = hWeight),
            h4 = headings.h4.copy(fontSize = h4Size.sp, fontWeight = hSubWeight),
            h5 = headings.h5.copy(fontSize = h5Size.sp, fontWeight = hSubWeight),
            h6 = headings.h6.copy(fontSize = h6Size.sp, fontWeight = hSubWeight),
        )

        blockquote = blockquote.copy(
            textStyle = if (useBlockquoteTextColorOverride) {
                SpanStyle(color = blockquoteTextColor, fontStyle = FontStyle.Italic)
            } else {
                blockquote.textStyle.copy(fontStyle = FontStyle.Italic)
            },
            backgroundColor = if (useBlockquoteBackground) blockquoteBgColor.copy(alpha = blockquoteBgAlpha) else Color.Transparent,
            barColor = blockquoteBorderColor.copy(alpha = blockquoteBorderAlpha),
            barWidth = blockquoteBorderWidth.dp,
            cornerRadius = blockquoteCornerRadius.dp,
        )

        indentSpaces = this@PlaygroundState.indentSpaces
        divider = divider.copy(
            thickness = dividerThickness.dp,
            lineStyle = dividerLineStyle,
            horizontalInset = dividerInset.dp,
        )
        lists = lists.copy(
            bullet = lists.bullet.copy(marker = bulletMarker),
            checkbox = lists.checkbox.copy(
                checkedText = SpanStyle(
                    textDecoration = if (checkedStrikethrough) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (checkedGrayOut) inline.strikethrough.color else Color.Unspecified,
                ),
                scale = checkboxScale,
                content = if (useCustomCheckbox) {
                    { checked, enabled ->
                        val accent = if (enabled) linkColor else Color.Gray
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .background(
                                    color = if (checked) accent else Color.Transparent,
                                    shape = CircleShape,
                                )
                                .border(width = 1.5.dp, color = accent, shape = CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) {
                                Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else null,
            ),
        )
        }
        return if (dark) HyphenStyleConfig.dark(overrides) else HyphenStyleConfig.light(overrides)
    }

    fun resetStyleConfig() {
        useBoldColorOverride = false
        boldColor = Color(0xFF1E293B)
        usePillBackgrounds = true
        useMentionPills = false
        highlightColor = Color(0xFFFDE047)
        highlightAlpha = 0.45f
        codeBgAlpha = 0.20f
        showCodeLanguagePicker = true
        showCodeCopyButton = true
        showCodeLineCountFooter = false
        useSyntaxHighlighting = true
        highlightTheme = SampleHighlightTheme.Atom
        linkColor = Color(0xFF2563EB)
        linkUnderline = true
        headingBold = true
        h1Size = 26f
        h2Size = 22f
        h3Size = 18f
        h4Size = 16f
        h5Size = 14f
        h6Size = 13f
        useBlockquoteTextColorOverride = false
        blockquoteTextColor = Color(0xFF64748B)
        useBlockquoteBackground = true
        blockquoteBgColor = Color(0xFF94A3B8)
        blockquoteBgAlpha = 0.12f
        blockquoteBorderColor = Color(0xFF64748B)
        blockquoteBorderAlpha = 0.6f
        blockquoteBorderWidth = 4f
        blockquoteCornerRadius = 4f
        userMentionColor = Color(0xFF2563EB)
        tagMentionColor = Color(0xFF16A34A)
        varMentionColor = Color(0xFF9333EA)
        bulletMarker = '•'
        checkboxScale = 0.85f
        useCustomCheckbox = false
        checkedStrikethrough = true
        checkedGrayOut = true
        dividerLineStyle = DividerLineStyle.Solid
        dividerThickness = 2f
        dividerInset = 0f
    }

    fun resetEditorConfig() {
        editorMode = EditorMode.BasicEditor
        currentLanguage = AppLanguage.English
        isRtl = false
        isReadOnly = false
        isEnabled = true
        showSuggestionsPopup = true
        fontSize = 15f
        horizontalPadding = 16f
        indentSpaces = 4
        useCursorColorOverride = false
        cursorColor = Color(0xFF3B82F6)
        showLabel = true
        labelText = "Document Content"
        useFloatingLabel = true
        showPlaceholder = true
        placeholderText = "Start typing markdown..."
        showSupportingText = false
        supportingText = "Markdown formatting enabled"
        isError = false
    }
}

enum class MobileTab {
    Editor,
    Styles,
    Config,
    Markdown,
    Inspector,
}
