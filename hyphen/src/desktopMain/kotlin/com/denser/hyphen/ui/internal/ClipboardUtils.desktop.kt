package com.denser.hyphen.ui.internal

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import com.denser.hyphen.state.HyphenTextState
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

@OptIn(ExperimentalComposeUiApi::class)
internal actual suspend fun writePlainTextClipboard(
    clipboard: Clipboard,
    label: String,
    text: String,
) {
    clipboard.setClipEntry(ClipEntry(StringSelection(text)))
}

@Composable
internal actual fun rememberMarkdownClipboard(
    state: HyphenTextState,
    clipboardLabel: String,
    bulletMarker: Char?,
): Clipboard {
    val snapshot = rememberCopiedSelectionSnapshot(state, clearOnCollapse = true)
    return rememberDelegatingMarkdownClipboard(LocalClipboard.current, snapshot) { markdown ->
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(markdown), null)
        true
    }
}
