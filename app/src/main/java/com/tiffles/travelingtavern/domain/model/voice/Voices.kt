package com.tiffles.travelingtavern.domain.model.voice

/**
 * A voice of this phone or of a voice service. [id] is the engine's or service's name for it. A service's voice has a
 * [name]; the phone's are "Voice [number]". [detail]: its language, or what the service says about it; may be empty.
 */
data class Voice(
    val id: String,
    val number: Int,
    val detail: String,
    val name: String? = null,
    val sample: VoiceSampleFrom = VoiceSampleFrom.Made(id)
)

/** Where a voice's sample comes from. */
sealed interface VoiceSampleFrom {
    /** Made when it is first played. [key]: tells it from every other voice's sample. */
    data class Made(val key: String) : VoiceSampleFrom

    /** The service has one ready, for free, at [url]. */
    data class Ready(val key: String, val url: String) : VoiceSampleFrom

    /** Free samples are all this service plays, and this voice has none. */
    data object Missing : VoiceSampleFrom
}

/**
 * The voices to pick from. This phone's: those installed, its own language's first, and [hasPhoneLanguage] says whether
 * there are any of those.
 */
data class Voices(val all: List<Voice>, val hasPhoneLanguage: Boolean = true) {

    /** The one for every character without their own; the first when none was chosen, or it is gone. */
    fun forEveryone(choices: VoiceChoices): Voice? = find(choices.everyone) ?: all.firstOrNull()

    /** [characterId]'s own voice; null when they have none, or it is gone. */
    fun ownVoice(characterId: String, choices: VoiceChoices): Voice? = find(choices.characters[characterId])

    /** The voice [characterId] is heard with. Null only when there are no voices. */
    fun forCharacter(characterId: String, choices: VoiceChoices): Voice? =
        ownVoice(characterId, choices) ?: forEveryone(choices)

    private fun find(id: String?): Voice? = all.firstOrNull { it.id == id }
}

/** The chosen voices, by [Voice.id]: one for [everyone], and [characters]' own, or [DEFAULT_VOICE], by character ID. */
data class VoiceChoices(val everyone: String? = null, val characters: Map<String, String> = emptyMap()) {

    /** The user chose the default voice for [characterId], or hasn't chosen one yet. */
    fun isDefault(characterId: String): Boolean = characters[characterId].let { it == null || it == DEFAULT_VOICE }

    companion object {
        /** In place of a voice's ID: the default voice, whichever that is. No engine or service calls a voice this. */
        const val DEFAULT_VOICE = "tt-default"
    }
}
