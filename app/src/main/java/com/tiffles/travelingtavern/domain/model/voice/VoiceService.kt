package com.tiffles.travelingtavern.domain.model.voice

/** Who makes the audio of the characters' voice notes. */
enum class VoiceService {
    /** Not set up: characters answer in text. */
    None,

    /** The voices that come with this phone. */
    ThisPhone,
    ElevenLabs,

    /** A free program on the user's own computer. */
    Kokoro,
    OpenRouter,

    /** Any service that copies how OpenAI does voices. */
    Other;

    /** One that SillyTavern asks for the audio, set up with Connect. */
    val isOutsidePhone: Boolean get() = this != None && this != ThisPhone

    /** Hearing a sample costs a little: the service has none ready, and it isn't free. */
    val hasPaidSamples: Boolean get() = this == OpenRouter || this == Other

    /** Making the audio of a voice note may cost money: the service isn't free. */
    val mayCharge: Boolean get() = isOutsidePhone && this != Kokoro

    companion object {
        /** The voice services, in the order they are offered. */
        val offered: List<VoiceService> = listOf(ElevenLabs, Kokoro, OpenRouter, Other)
    }
}

/** How saving one of the voice settings ended. */
enum class VoiceServiceChange {
    Saved,

    /** The voice settings come from a newer version of the app, so nothing was changed. */
    Newer,
    Failed
}
