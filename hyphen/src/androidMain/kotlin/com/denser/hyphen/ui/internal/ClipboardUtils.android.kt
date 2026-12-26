package com.denser.hyphen.ui.internal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import com.denser.hyphen.state.HyphenTextState

@OptIn(ExperimentalComposeUiApi::class)
internal actual suspend fun writePlainTextClipboard(
    clipboard: Clipboard,
    label: String,
    text: String,
) {
    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text)))
}

@Composable
internal actual fun rememberMarkdownClipboard(
    state: HyphenTextState,
    clipboardLabel: String,
    bulletMarker: Char?,
): Clipboard {
    val context = LocalContext.current
    val snapshot = rememberCopiedSelectionSnapshot(state, clearOnCollapse = false)

    DisposableEffect(state, clipboardLabel, snapshot, bulletMarker) {
        val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        var lastMarkdownWrite: String? = null

        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            if (!state.isFocused) return@OnPrimaryClipChangedListener

            val markdown = markdownForCopiedClip(
                clipText = clipboardManager.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text,
                lastMarkdownWrite = lastMarkdownWrite,
                text = snapshot.text,
                spans = snapshot.spans,
                selection = snapshot.selection,
                bulletMarker = bulletMarker,
            ) ?: return@OnPrimaryClipChangedListener

            lastMarkdownWrite = markdown
            clipboardManager.setPrimaryClip(ClipData.newPlainText(clipboardLabel, markdown))
        }

        clipboardManager.addPrimaryClipChangedListener(listener)
        onDispose { clipboardManager.removePrimaryClipChangedListener(listener) }
    }

    return LocalClipboard.current
}
