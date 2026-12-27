package com.tiffles.travelingtavern.domain.model.presets

import com.tiffles.travelingtavern.domain.model.SavedNames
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
    /** Null when [typed] can be used beside [names]. [renaming]: the preset's name now; keeping it is no error. */
    fun check(typed: String, names: List<String>, renaming: String? = null): PresetNameError? {
        val name = SavedNames.clean(typed)
        return when {
            name.isEmpty() -> PresetNameError.Empty
            typed.trim() == renaming -> null
            renaming != null && plain(name) == plain(renaming) -> PresetNameError.OnlyCaseOrAccents
            names.any { it != renaming && it.lowercase() == name.lowercase() } -> PresetNameError.Taken
            else -> null
        }
    }

    /**
     * The name to suggest for a file called [fileName]: without `.json`, or [fallback] when nothing usable is left,
     * with " (2)", " (3)" … when one of [names] has it.
     */
    fun suggest(fileName: String, names: List<String>, fallback: String): String {
        val base = SavedNames.clean(fileName.trim().replace(JSON_ENDING, "")).ifEmpty { fallback }
        val taken = names.map { it.lowercase() }.toSet()
        return SavedNames.free(base) { it.lowercase() in taken }
    }

    /** [text] as a name field takes it. */
    fun limit(text: String): String = SavedNames.limit(text)

    private fun plain(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()

    private val JSON_ENDING = Regex("\\.json$", RegexOption.IGNORE_CASE)
    private val ACCENTS = Regex("[\\u0300-\\u036f]")
}
