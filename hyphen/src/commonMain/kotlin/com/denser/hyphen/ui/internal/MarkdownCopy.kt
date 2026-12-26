package com.denser.hyphen.ui.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.text.TextRange
import com.denser.hyphen.markdown.MarkdownSerializer
import com.denser.hyphen.model.MarkupStyleRange
import com.denser.hyphen.state.HyphenTextState

internal expect suspend fun writePlainTextClipboard(
    clipboard: Clipboard,
    label: String,
    text: String,
)

internal class CopiedSelectionSnapshot(state: HyphenTextState) {
    var selection by mutableStateOf(state.selection)
    var text by mutableStateOf(state.text)
    var spans by mutableStateOf<List<MarkupStyleRange>>(emptyList())

    fun sync(state: HyphenTextState, clearOnCollapse: Boolean) {
        if ((clearOnCollapse && state.isFocused) || state.selection.start != state.selection.end) {
            selection = state.selection
            text = state.text
            spans = state.spans.toList()
        }
    }

    fun serializeOrNull(): String? {
        val start = minOf(selection.start, selection.end)
        val end = maxOf(selection.start, selection.end)
        if (start >= end || end > text.length) return null
        return MarkdownSerializer.serialize(text, spans, start, end)
    }
}

@Composable
internal fun rememberCopiedSelectionSnapshot(
    state: HyphenTextState,
    clearOnCollapse: Boolean = true,
): CopiedSelectionSnapshot {
    val snapshot = remember(state) { CopiedSelectionSnapshot(state) }
    snapshot.sync(state, clearOnCollapse)
    return snapshot
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun rememberDelegatingMarkdownClipboard(
    originalClipboard: Clipboard,
    snapshot: CopiedSelectionSnapshot,
    onWriteMarkdown: suspend (String) -> Boolean,
): Clipboard {
    val currentWrite by rememberUpdatedState(onWriteMarkdown)
    return remember(originalClipboard, snapshot) {
        object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = originalClipboard.getClipEntry()

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                val markdown = if (clipEntry != null) snapshot.serializeOrNull() else null
                if (markdown == null || !currentWrite(markdown)) {
                    originalClipboard.setClipEntry(clipEntry)
                }
            }

            override val nativeClipboard: NativeClipboard
                get() = originalClipboard.nativeClipboard
        }
    }
}

/**
 * Returns the Markdown to put on the clipboard in place of [clipText], or `null` if the clip is
 * our own write, was not copied from [selection], or needs no change.
 */
internal fun markdownForCopiedClip(
    clipText: CharSequence?,
    lastMarkdownWrite: String?,
    text: String,
    spans: List<MarkupStyleRange>,
    selection: TextRange,
    bulletMarker: Char? = null,
): String? {
    val clip = clipText?.toString() ?: return null
    if (clip == lastMarkdownWrite || selection.collapsed || selection.max > text.length) return null

    val start = selection.min
    val end = selection.max
    val normalizedClip = clip.filterNot { it == '​' || it == '‎' }.replace(' ', ' ')
    if (normalizedClip != copiedPlainText(text, spans, start, end, bulletMarker)) return null

    return MarkdownSerializer.serialize(text, spans, start, end).takeIf { it != clip }
}

/**
 * The text field copies its visual text, where checkbox prefixes are two spaces and blockquote
 * prefixes are hidden (see [HyphenOutputTransformation]).
 */
internal fun copiedPlainText(
    text: String,
    spans: List<MarkupStyleRange>,
    start: Int,
    end: Int,
    bulletMarker: Char? = null,
): String = VisualTransform.plainCopiedText(text, spans, start, end, bulletMarker)
