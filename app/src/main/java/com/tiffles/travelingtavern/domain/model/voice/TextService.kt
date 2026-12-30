package com.tiffles.travelingtavern.domain.model.voice

/** Who turns the user's own voice notes into text. */
enum class TextService {
    /** This phone's speech recognition. */
    ThisPhone,
    ElevenLabs,
    Groq,
    Mistral,
    OpenAi;

    companion object {
        /** The services, in the order they are offered. */
        val offered: List<TextService> = listOf(ElevenLabs, Groq, Mistral, OpenAi)
    }
}
