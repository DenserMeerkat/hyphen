package com.denser.hyphen.state

/**
 * Opaque, immutable snapshot of editor text, selection, and formatting spans
 * used for instant undo/redo restoration without re-parsing Markdown.
 */
class HyphenSnapshot internal constructor(
    internal val data: EditorSnapshot,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is HyphenSnapshot && data == other.data)

    override fun hashCode(): Int = data.hashCode()
}
