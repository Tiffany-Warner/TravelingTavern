package com.tiffles.travelingtavern.domain.model.appearance

/** How messages look in visual novel mode: on cards ([Boxes]), or straight on the picture under a tint ([Immersion]). */
enum class MessageLook { Boxes, Immersion }

/**
 * How much of the screen the text gets in visual novel mode: what lies below the character's face, or everything up to the top bar.
 * The picture is the same in both.
 */
enum class TextRoom { HalfScreen, FullScreen }

/** Visual novel mode, for all characters: the character's picture fills the chat. */
data class VisualNovelSettings(
    val isOn: Boolean = false,
    val messages: MessageLook = MessageLook.Boxes,
    val room: TextRoom = TextRoom.HalfScreen
)
