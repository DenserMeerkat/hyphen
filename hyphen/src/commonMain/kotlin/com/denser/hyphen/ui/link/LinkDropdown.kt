package com.denser.hyphen.ui.link

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.denser.hyphen.Res
import com.denser.hyphen.content_copy_24dp
import com.denser.hyphen.edit_square_24dp
import com.denser.hyphen.link_off_24dp
import com.denser.hyphen.open_in_new_24dp
import com.denser.hyphen.ui.interaction.HyphenLinkScope
import com.denser.hyphen.ui.interaction.HyphenSpanPopover
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

@Composable
fun HyphenLinkActions(
    scope: HyphenLinkScope,
    modifier: Modifier = Modifier,
    showUrlHeader: Boolean = true,
    onDismiss: () -> Unit = { scope.dismiss() },
) {
    Column(modifier = modifier.padding(vertical = 4.dp)) {
        if (showUrlHeader && scope.url.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Text(
                        text = scope.url,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 2.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }

        if (scope.url.isNotBlank()) {
            LinkMenuRow(
                label = "Follow Link",
                icon = Res.drawable.open_in_new_24dp,
                onClick = {
                    onDismiss()
                    scope.follow()
                },
            )
        }

        if (!scope.isReadOnly) {
            LinkMenuRow(
                label = "Edit Link",
                icon = Res.drawable.edit_square_24dp,
                onClick = {
                    onDismiss()
                    scope.state.editLink(scope.span)
                },
            )
        }

        if (scope.url.isNotBlank()) {
            LinkMenuRow(
                label = "Copy URL",
                icon = Res.drawable.content_copy_24dp,
                onClick = {
                    scope.copyUrl()
                    onDismiss()
                },
            )
        }

        if (!scope.isReadOnly) {
            LinkMenuRow(
                label = "Remove Link",
                icon = Res.drawable.link_off_24dp,
                onClick = {
                    scope.state.removeSpan(scope.span)
                    onDismiss()
                },
            )
        }
    }
}

@Composable
internal fun LinkDropdown(scope: HyphenLinkScope) {
    HyphenSpanPopover(
        onDismiss = { scope.dismiss() },
        focusable = true,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(min = 180.dp, max = 260.dp),
        ) {
            HyphenLinkActions(scope = scope)
        }
    }
}

@Composable
private fun LinkMenuRow(
    label: String,
    icon: DrawableResource,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
