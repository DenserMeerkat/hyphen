package com.denser.hyphen.ui.internal

import com.denser.hyphen.state.HyphenTextState

internal object HyphenOffsetMapper {
    fun toVisual(originalOffset: Int, state: HyphenTextState): Int =
        VisualTransform.toVisual(
            originalOffset = originalOffset,
            edits = VisualTransform.buildEdits(state.textFieldState.text, state.spans),
        )
}
