package com.denser.hyphen.sample.shared

import androidx.compose.ui.platform.Clipboard
import kotlinx.browser.window

@OptIn(ExperimentalWasmJsInterop::class)
internal actual suspend fun copyPlainText(clipboard: Clipboard, text: String) {
    window.navigator.clipboard.writeText(text)
}
