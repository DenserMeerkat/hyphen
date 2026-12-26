package com.denser.hyphen.sample.shared.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.denser.hyphen.model.MarkupStyle
import com.denser.hyphen.ui.interaction.HyphenMentionScope
import com.denser.hyphen.ui.interaction.HyphenSpanPopover
import org.jetbrains.compose.resources.DrawableResource
import hyphen.sample.shared.generated.resources.Res
import hyphen.sample.shared.generated.resources.bolt_24dp
import hyphen.sample.shared.generated.resources.content_copy_24dp
import hyphen.sample.shared.generated.resources.label_24dp
import hyphen.sample.shared.generated.resources.mail_24dp
import hyphen.sample.shared.generated.resources.notifications_24dp
import hyphen.sample.shared.generated.resources.person_24dp
import hyphen.sample.shared.generated.resources.refresh_24dp
import hyphen.sample.shared.generated.resources.restore_page_24dp
import hyphen.sample.shared.generated.resources.search_24dp
import org.jetbrains.compose.resources.painterResource

@Composable
fun SampleMentionDropdown(
    mention: HyphenMentionScope,
    onCopyId: ((String) -> Unit)? = null,
) {
    HyphenSpanPopover(
        onDismiss = { mention.dismiss() },
        focusable = true,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(min = 190.dp, max = 250.dp),
        ) {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = "${mention.scheme.replaceFirstChar { it.uppercase() }}: ${mention.displayText}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                when (mention.scheme) {
                    "user" -> {
                        MentionMenuRow("View Profile", Res.drawable.person_24dp) { mention.dismiss() }
                        MentionMenuRow("Send Message", Res.drawable.mail_24dp) { mention.dismiss() }
                    }
                    "tag" -> {
                        MentionMenuRow("Search ${mention.displayText}", Res.drawable.search_24dp) { mention.dismiss() }
                        MentionMenuRow("Follow Tag", Res.drawable.notifications_24dp) { mention.dismiss() }
                    }
                    "var" -> {
                        MentionMenuRow("Refresh Value", Res.drawable.refresh_24dp) { mention.dismiss() }
                    }
                }

                MentionMenuRow("Copy ID", Res.drawable.content_copy_24dp) {
                    mention.copyId()
                    onCopyId?.invoke(mention.id)
                    mention.dismiss()
                }
                if (!mention.isReadOnly) {
                    MentionMenuRow("Remove Mention", Res.drawable.restore_page_24dp) {
                        mention.delete()
                    }
                }
            }
        }
    }
}

@Composable
private fun MentionMenuRow(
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
            painterResource(icon),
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

@Composable
fun SampleMentionHoverCard(mention: MarkupStyle.Mention) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 8.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.widthIn(min = 180.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(
                        when (mention.scheme) {
                            "user" -> Res.drawable.person_24dp
                            "tag" -> Res.drawable.label_24dp
                            "var" -> Res.drawable.bolt_24dp
                            else -> Res.drawable.restore_page_24dp
                        }
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = mention.display,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Scheme: ${mention.scheme}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "ID: ${mention.id}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
