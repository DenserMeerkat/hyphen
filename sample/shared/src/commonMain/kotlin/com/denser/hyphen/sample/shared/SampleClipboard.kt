package com.denser.hyphen.sample.shared

import androidx.compose.ui.platform.Clipboard

internal expect suspend fun copyPlainText(clipboard: Clipboard, text: String)
