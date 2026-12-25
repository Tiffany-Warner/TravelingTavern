package com.tiffles.travelingtavern.domain.model.presets

import java.text.Normalizer

/** Why a preset can't have a name. */
enum class PresetNameError {
    Empty,
    Taken,

    /** A rename that only changes capital letters or accents: on Windows that is the same file. */
    OnlyCaseOrAccents
}

/** The check of a preset's name on the phone. SillyTavern's page checks again, against the server. */
object PresetNames {
    const val MAX_LENGTH = 100

    /** Null when [typed] can be used beside [names]. [renaming]: the preset's name now; keeping it is no error. */
    fun check(typed: String, names: List<String>, renaming: String? = null): PresetNameError? {
        val name = typed.trim()
        return when {
            name.isEmpty() -> PresetNameError.Empty
            name == renaming -> null
            renaming != null && plain(name) == plain(renaming) -> PresetNameError.OnlyCaseOrAccents
            names.any { it != renaming && it.lowercase() == name.lowercase() } -> PresetNameError.Taken
            else -> null
        }
    }

    /** [text] as a name field takes it: no longer than [MAX_LENGTH], and never half an emoji. */
    fun limit(text: String): String {
        val cut = text.take(MAX_LENGTH)
        return if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut
    }

    private fun plain(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()

    private val ACCENTS = Regex("[\\u0300-\\u036f]")
}
