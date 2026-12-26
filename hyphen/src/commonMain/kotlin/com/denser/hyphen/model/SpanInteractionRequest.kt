package com.denser.hyphen.model

enum class SpanTrigger {
    Tap,
    PrimaryModifierClick,
    SecondaryClick,
    LongPress,
    Hover,
    Programmatic,
}

enum class SpanInputDevice {
    Touch,
    Mouse,
    Stylus,
    Keyboard,
    Programmatic,
}

data class SpanInteractionRequest(
    val span: MarkupStyleRange,
    val trigger: SpanTrigger = SpanTrigger.Programmatic,
    val inputDevice: SpanInputDevice = SpanInputDevice.Programmatic,
    val overlappingSpans: List<MarkupStyleRange> = listOf(span),
    val hitOffset: Int = span.start,
)
