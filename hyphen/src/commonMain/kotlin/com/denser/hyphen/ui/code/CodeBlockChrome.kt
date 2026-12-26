package com.denser.hyphen.ui.code

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.denser.hyphen.ui.interaction.CodeBlockScope
import com.denser.hyphen.ui.interaction.HyphenSpanPopover
import com.denser.hyphen.ui.style.CodeChipStyle
import kotlinx.coroutines.delay

/** Tracks whether the owning fence line is scrolled into the viewport so popups/copied state reset off-screen. */
internal val LocalCodeSlotVisible = compositionLocalOf { true }

/**
 * Default dropdown chip for switching a fenced code block's language.
 *
 * Opens its menu inside a [HyphenSpanPopover] window so it escapes the fence line's height clip.
 * Non-interactive (no chevron) when `scope.isReadOnly` is `true` or `!scope.enabled`.
 *
 * @param menuContent Optional custom dropdown content; invoke `dismiss` to close the popover.
 */
@Composable
fun CodeLanguagePicker(
    scope: CodeBlockScope,
    modifier: Modifier = Modifier,
    style: CodeChipStyle = scope.chipStyle,
    menuContent: (@Composable (dismiss: () -> Unit) -> Unit)? = null,
) {
    val isVisible = LocalCodeSlotVisible.current
    val interactive = scope.enabled && !scope.isReadOnly
    var expanded by remember(scope.span) { mutableStateOf(false) }

    LaunchedEffect(scope.span, interactive, isVisible) {
        if (!interactive || !isVisible) expanded = false
    }

    val contentColor = style.contentColor.takeOrElse { scope.textColor }
    val displayLabel = scope.displayLanguage

    Box(modifier = modifier) {
        CodeChipSurface(
            style = style,
            fallbackColor = scope.textColor,
            interactive = interactive,
            onClick = { expanded = !expanded },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                ChipLabel(displayLabel, style, contentColor)
                if (interactive) {
                    ChevronIcon(contentColor)
                }
            }
        }

        if (expanded && interactive) {
            HyphenSpanPopover(
                onDismiss = { expanded = false },
                focusable = true,
            ) {
                if (menuContent != null) {
                    menuContent { expanded = false }
                } else {
                    LanguageMenu(
                        languages = scope.languages,
                        selected = displayLabel,
                        onSelect = { lang ->
                            expanded = false
                            scope.setLanguage(lang)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Default copy button for a fenced code block footer.
 *
 * Copies only the code body (without fence markers) via the raw unintercepted clipboard and
 * remains enabled in `readOnly` mode (disabled only when `!scope.enabled`).
 */
@Composable
fun CodeCopyButton(
    scope: CodeBlockScope,
    modifier: Modifier = Modifier,
    style: CodeChipStyle = scope.chipStyle,
    label: String = "Copy",
    copiedLabel: String = "Copied",
    copiedDurationMillis: Long = 1500L,
) {
    val isVisible = LocalCodeSlotVisible.current
    var copied by remember(scope.code) { mutableStateOf(false) }

    LaunchedEffect(copied, isVisible) {
        if (!isVisible) {
            copied = false
        } else if (copied) {
            delay(copiedDurationMillis)
            copied = false
        }
    }

    val contentColor = style.contentColor.takeOrElse { scope.textColor }
    CodeChipSurface(
        style = style,
        fallbackColor = scope.textColor,
        interactive = scope.enabled,
        onClick = {
            scope.copyCode()
            copied = true
        },
        modifier = modifier,
    ) {
        ChipLabel(if (copied) copiedLabel else label, style, contentColor)
    }
}

@Composable
private fun CodeChipSurface(
    style: CodeChipStyle,
    fallbackColor: Color,
    interactive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val bgColor = style.backgroundColor.takeOrElse { MaterialTheme.colorScheme.surfaceContainerHigh }
    val borderColor = style.borderColor.takeOrElse { fallbackColor.copy(alpha = 0.25f) }
    Surface(
        shape = style.shape,
        color = bgColor,
        border = if (style.borderWidth > 0.dp) BorderStroke(style.borderWidth, borderColor) else null,
        modifier = modifier
            .then(if (interactive) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .clickable(enabled = interactive, onClick = onClick),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = style.horizontalPadding, vertical = style.verticalPadding),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@Composable
private fun ChipLabel(text: String, style: CodeChipStyle, color: Color) {
    Text(
        text = text,
        fontSize = style.fontSize,
        lineHeight = if (style.fontSize.isSp) (style.fontSize.value + 3f).sp else TextUnit.Unspecified,
        fontFamily = FontFamily.Monospace,
        color = color,
        maxLines = 1,
    )
}

@Composable
private fun ChevronIcon(color: Color) {
    Canvas(modifier = Modifier.size(8.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.15f, size.height * 0.35f)
            lineTo(size.width * 0.5f, size.height * 0.7f)
            lineTo(size.width * 0.85f, size.height * 0.35f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun LanguageMenu(
    languages: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.widthIn(min = 120.dp, max = 180.dp).heightIn(max = 260.dp),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
        ) {
            for (lang in languages) {
                val isSelected = lang.equals(selected, ignoreCase = true)
                Surface(
                    color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(lang) },
                ) {
                    Text(
                        text = lang,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}
