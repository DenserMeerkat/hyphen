package com.denser.hyphen.ui.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import com.denser.hyphen.state.HyphenTextState
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.clipboard.ClipboardEvent
import org.w3c.dom.events.Event

@OptIn(ExperimentalWasmJsInterop::class)
internal actual suspend fun writePlainTextClipboard(
    clipboard: Clipboard,
    label: String,
    text: String,
) {
    window.navigator.clipboard.writeText(text)
}

@OptIn(ExperimentalWasmJsInterop::class)
@Composable
internal actual fun rememberMarkdownClipboard(
    state: HyphenTextState,
    clipboardLabel: String,
    bulletMarker: Char?,
): Clipboard {
    val snapshot = rememberCopiedSelectionSnapshot(state, clearOnCollapse = true)

    DisposableEffect(state, snapshot) {
        val copyCutListener: (Event) -> Unit = listener@{ event ->
            if (!state.isFocused) return@listener
            val clipboardEvent = event as? ClipboardEvent ?: return@listener
            val markdown = snapshot.serializeOrNull() ?: return@listener
            clipboardEvent.preventDefault()
            clipboardEvent.clipboardData?.setData("text/plain", markdown)
        }

        document.addEventListener("copy", copyCutListener)
        document.addEventListener("cut", copyCutListener)
        onDispose {
            document.removeEventListener("copy", copyCutListener)
            document.removeEventListener("cut", copyCutListener)
        }
    }

    return rememberDelegatingMarkdownClipboard(LocalClipboard.current, snapshot) { markdown ->
        try {
            window.navigator.clipboard.writeText(markdown)
            true
        } catch (_: Exception) {
            false
        }
    }
}
