package com.tiffles.travelingtavern.domain.model.chats

/** What the Scene sheet can ask the character for: one reply per tap. */
enum class SceneAction {
    /** An ordinary reply in which something unexpected happens. */
    StirThingsUp,

    /** The last scene retold the way the character saw it, in a message the model doesn't read back. */
    TheirSide,

    /** A reply of only spoken words, shown as a voice note. */
    VoiceNote
}
