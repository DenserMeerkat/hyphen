package com.denser.hyphen.sample.shared

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import java.awt.datatransfer.StringSelection

@OptIn(ExperimentalComposeUiApi::class)
internal actual suspend fun copyPlainText(clipboard: Clipboard, text: String) {
    clipboard.setClipEntry(ClipEntry(StringSelection(text)))
}
