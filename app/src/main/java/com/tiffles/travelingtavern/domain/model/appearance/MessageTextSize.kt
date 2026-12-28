package com.tiffles.travelingtavern.domain.model.appearance

/**
 * How large the text of messages is in every chat. [scale] multiplies the usual size, so the choices stay in
 * order when a larger font is set in SillyTavern.
 */
enum class MessageTextSize(val scale: Double) {
    Small(0.875),
    Standard(1.0),
    Large(1.2),
    ExtraLarge(1.375)
}
