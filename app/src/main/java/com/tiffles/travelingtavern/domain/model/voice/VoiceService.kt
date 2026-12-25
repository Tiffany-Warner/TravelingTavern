package com.tiffles.travelingtavern.domain.model.voice

/** Who makes the audio of the characters' voice notes. */
enum class VoiceService {
    /** Not set up: characters answer in text. */
    None,

    /** The voices that come with this phone. */
    ThisPhone
}

/** How saving the voice service in SillyTavern's settings ended. */
enum class VoiceServiceChange {
    Saved,

    /** The voice settings come from a newer version of the app, so nothing was changed. */
    Newer,
    Failed
}
