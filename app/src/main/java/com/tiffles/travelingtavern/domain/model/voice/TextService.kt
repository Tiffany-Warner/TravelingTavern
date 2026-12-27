package com.tiffles.travelingtavern.domain.model.voice

/** Who turns the user's own voice notes into text. */
enum class TextService {
    /** This phone's speech recognition. */
    ThisPhone,
    ElevenLabs,
    Groq,
    Mistral,
    OpenAi;

    /** SillyTavern has one active key for this service, and the chats use it too. */
    val sharesKeyWithChats: Boolean get() = this == Groq || this == Mistral || this == OpenAi

    companion object {
        /** The services, in the order they are offered. */
        val offered: List<TextService> = listOf(ElevenLabs, Groq, Mistral, OpenAi)
    }
}
