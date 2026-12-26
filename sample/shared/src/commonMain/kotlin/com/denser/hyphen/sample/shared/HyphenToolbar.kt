package com.denser.hyphen.sample.shared

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.state.HyphenTextState
import org.jetbrains.compose.resources.DrawableResource
import hyphen.sample.shared.generated.resources.Res
import hyphen.sample.shared.generated.resources.check_box_24dp
import hyphen.sample.shared.generated.resources.checklist_24dp
import hyphen.sample.shared.generated.resources.code_24dp
import hyphen.sample.shared.generated.resources.code_blocks_24dp
import hyphen.sample.shared.generated.resources.format_bold_24dp
import hyphen.sample.shared.generated.resources.format_ink_highlighter_24dp
import hyphen.sample.shared.generated.resources.format_italic_24dp
import hyphen.sample.shared.generated.resources.format_list_bulleted_24dp
import hyphen.sample.shared.generated.resources.format_list_numbered_24dp
import hyphen.sample.shared.generated.resources.format_quote_24dp
import hyphen.sample.shared.generated.resources.format_strikethrough_24dp
import hyphen.sample.shared.generated.resources.format_underlined_24dp
import hyphen.sample.shared.generated.resources.redo_24dp
import hyphen.sample.shared.generated.resources.undo_24dp
import hyphen.sample.shared.generated.resources.format_h1_24dp
import hyphen.sample.shared.generated.resources.format_h2_24dp
import hyphen.sample.shared.generated.resources.format_h3_24dp
import hyphen.sample.shared.generated.resources.format_h4_24dp
import hyphen.sample.shared.generated.resources.format_h5_24dp
import hyphen.sample.shared.generated.resources.format_h6_24dp
import hyphen.sample.shared.generated.resources.link_24dp
import hyphen.sample.shared.generated.resources.person_24dp
import hyphen.sample.shared.generated.resources.label_24dp
import hyphen.sample.shared.generated.resources.bolt_24dp

@Composable
fun HyphenToolbar(
    state: HyphenTextState,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Box(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.horizontalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FormatToggleButton(
                    icon = Res.drawable.format_bold_24dp,
                    contentDescription = "Bold",
                    isActive = state.hasStyle(MarkupStyle.Bold),
                    onClick = { state.toggleStyle(MarkupStyle.Bold) }
                )

                FormatToggleButton(
                    icon = Res.drawable.format_italic_24dp,
                    contentDescription = "Italic",
                    isActive = state.hasStyle(MarkupStyle.Italic),
                    onClick = { state.toggleStyle(MarkupStyle.Italic) }
                )

                FormatToggleButton(
                    icon = Res.drawable.format_underlined_24dp,
                    contentDescription = "Underline",
                    isActive = state.hasStyle(MarkupStyle.Underline),
                    onClick = { state.toggleStyle(MarkupStyle.Underline) }
                )

                FormatToggleButton(
                    icon = Res.drawable.format_strikethrough_24dp,
                    contentDescription = "Strikethrough",
                    isActive = state.hasStyle(MarkupStyle.Strikethrough),
                    onClick = { state.toggleStyle(MarkupStyle.Strikethrough) }
                )

                FormatToggleButton(
                    icon = Res.drawable.format_ink_highlighter_24dp,
                    contentDescription = "Highlight",
                    isActive = state.hasStyle(MarkupStyle.Highlight),
                    onClick = { state.toggleStyle(MarkupStyle.Highlight) }
                )

                FormatToggleButton(
                    icon = Res.drawable.code_24dp,
                    contentDescription = "Inline Code",
                    isActive = state.hasStyle(MarkupStyle.InlineCode),
                    onClick = { state.toggleStyle(MarkupStyle.InlineCode) }
                )

                FormatToggleButton(
                    icon = Res.drawable.link_24dp,
                    contentDescription = "Link",
                    isActive = state.hasStyle(MarkupStyle.Link("")),
                    onClick = { state.toggleLink() }
                )

                VerticalDivider(modifier = Modifier.height(16.dp).padding(horizontal = 2.dp), color = MaterialTheme.colorScheme.outlineVariant)

                FormatToggleButton(
                    icon = Res.drawable.person_24dp,
                    contentDescription = "Mention User",
                    isActive = state.activeTrigger?.config?.trigger == "@",
                    onClick = { state.insertText("@") }
                )

                FormatToggleButton(
                    icon = Res.drawable.label_24dp,
                    contentDescription = "Mention Tag",
                    isActive = state.activeTrigger?.config?.trigger == "#",
                    onClick = { state.insertText("#") }
                )

                FormatToggleButton(
                    icon = Res.drawable.bolt_24dp,
                    contentDescription = "Insert Variable",
                    isActive = state.activeTrigger?.config?.trigger == "{",
                    onClick = { state.insertText("{") }
                )

                VerticalDivider(modifier = Modifier.height(16.dp).padding(horizontal = 2.dp), color = MaterialTheme.colorScheme.outlineVariant)

                FormatToggleButton(
                    icon = Res.drawable.format_h1_24dp,
                    contentDescription = "Heading 1",
                    isActive = state.hasStyle(MarkupStyle.H1),
                    onClick = { state.toggleStyle(MarkupStyle.H1) }
                )
                FormatToggleButton(
                    icon = Res.drawable.format_h2_24dp,
                    contentDescription = "Heading 2",
                    isActive = state.hasStyle(MarkupStyle.H2),
                    onClick = { state.toggleStyle(MarkupStyle.H2) }
                )
                FormatToggleButton(
                    icon = Res.drawable.format_h3_24dp,
                    contentDescription = "Heading 3",
                    isActive = state.hasStyle(MarkupStyle.H3),
                    onClick = { state.toggleStyle(MarkupStyle.H3) }
                )
                FormatToggleButton(
                    icon = Res.drawable.format_h4_24dp,
                    contentDescription = "Heading 4",
                    isActive = state.hasStyle(MarkupStyle.H4),
                    onClick = { state.toggleStyle(MarkupStyle.H4) }
                )
                FormatToggleButton(
                    icon = Res.drawable.format_h5_24dp,
                    contentDescription = "Heading 5",
                    isActive = state.hasStyle(MarkupStyle.H5),
                    onClick = { state.toggleStyle(MarkupStyle.H5) }
                )
                FormatToggleButton(
                    icon = Res.drawable.format_h6_24dp,
                    contentDescription = "Heading 6",
                    isActive = state.hasStyle(MarkupStyle.H6),
                    onClick = { state.toggleStyle(MarkupStyle.H6) }
                )

                VerticalDivider(modifier = Modifier.height(16.dp).padding(horizontal = 2.dp), color = MaterialTheme.colorScheme.outlineVariant)

                FormatToggleButton(
                    icon = Res.drawable.format_quote_24dp,
                    contentDescription = "Blockquote",
                    isActive = state.hasStyle(MarkupStyle.Blockquote),
                    onClick = { state.toggleStyle(MarkupStyle.Blockquote) }
                )

                FormatToggleButton(
                    icon = Res.drawable.code_blocks_24dp,
                    contentDescription = "Code Block",
                    isActive = state.isInCodeBlock(),
                    onClick = { state.toggleCodeBlock() }
                )

                FormatToggleButton(
                    icon = Res.drawable.format_list_bulleted_24dp,
                    contentDescription = "Bullet List",
                    isActive = state.hasStyle(MarkupStyle.BulletList),
                    onClick = { state.toggleStyle(MarkupStyle.BulletList) }
                )

                FormatToggleButton(
                    icon = Res.drawable.format_list_numbered_24dp,
                    contentDescription = "Ordered List",
                    isActive = state.hasStyle(MarkupStyle.OrderedList),
                    onClick = { state.toggleStyle(MarkupStyle.OrderedList) }
                )

                FormatToggleButton(
                    icon = Res.drawable.checklist_24dp,
                    contentDescription = "Task List",
                    isActive = state.hasStyle(MarkupStyle.CheckboxUnchecked) || state.hasStyle(MarkupStyle.CheckboxChecked),
                    onClick = { state.toggleStyle(MarkupStyle.CheckboxUnchecked) }
                )

                FormatToggleButton(
                    icon = Res.drawable.check_box_24dp,
                    contentDescription = "Mark as Done",
                    isActive = state.hasStyle(MarkupStyle.CheckboxChecked),
                    onClick = { state.toggleCheckbox() },
                    enabled = state.hasStyle(MarkupStyle.CheckboxUnchecked) || state.hasStyle(MarkupStyle.CheckboxChecked),
                )

                Spacer(Modifier.width(4.dp))
            }
        }

        VerticalDivider(
            modifier = Modifier
                .height(24.dp)
                .padding(horizontal = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )

        IconButton(
            onClick = { state.undo() },
            enabled = state.canUndo,
            modifier = Modifier
                .size(36.dp)
                .focusProperties { canFocus = false },
            colors = IconButtonDefaults.iconButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
        ) {
            Icon(
                painterResource(Res.drawable.undo_24dp),
                contentDescription = "Undo",
                modifier = Modifier.size(20.dp)
            )
        }

        IconButton(
            onClick = { state.redo() },
            enabled = state.canRedo,
            modifier = Modifier
                .size(36.dp)
                .focusProperties { canFocus = false },
            colors = IconButtonDefaults.iconButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
        ) {
            Icon(
                painterResource(Res.drawable.redo_24dp),
                contentDescription = "Redo",
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun FormatToggleButton(
    isActive: Boolean,
    onClick: () -> Unit,
    icon: DrawableResource,
    contentDescription: String? = null,
    enabled: Boolean = true,
) {
    IconToggleButton(
        checked = isActive,
        onCheckedChange = { onClick() },
        modifier = Modifier
            .size(40.dp)
            .focusProperties { canFocus = false },
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = IconButtonDefaults.iconToggleButtonColors(
            checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    ) {
        Icon(
            painterResource(icon),
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp)
        )
    }
}