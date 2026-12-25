package com.tiffles.travelingtavern.domain.model.voice

/** One of this phone's voices: "Voice [number]", speaking [language] ("English (US)"). [id] is the engine's name for it. */
data class PhoneVoice(val id: String, val number: Int, val language: String)

/** The voices installed on this phone, its own language's first. [hasPhoneLanguage]: whether there are any of those. */
data class PhoneVoices(val all: List<PhoneVoice>, val hasPhoneLanguage: Boolean) {

    /** The one for every character without their own; the first when none was chosen, or it is gone. */
    fun forEveryone(choices: PhoneVoiceChoices): PhoneVoice? = find(choices.everyone) ?: all.firstOrNull()

    /** [characterId]'s own voice; null when they have none, or it is gone. */
    fun ownVoice(characterId: String, choices: PhoneVoiceChoices): PhoneVoice? = find(choices.characters[characterId])

    /** The voice [characterId] is heard with. Null only when the phone has no voices. */
    fun forCharacter(characterId: String, choices: PhoneVoiceChoices): PhoneVoice? =
        ownVoice(characterId, choices) ?: forEveryone(choices)

    private fun find(id: String?): PhoneVoice? = all.firstOrNull { it.id == id }
}

/** The voices chosen on this phone, by [PhoneVoice.id]: one for [everyone], and [characters]' own by character ID. */
data class PhoneVoiceChoices(val everyone: String? = null, val characters: Map<String, String> = emptyMap())
