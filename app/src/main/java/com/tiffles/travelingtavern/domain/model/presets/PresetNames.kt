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
        val name = clean(typed)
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
        val base = clean(fileName.trim().replace(JSON_ENDING, "")).ifEmpty { fallback }
        val taken = names.map { it.lowercase() }.toSet()
        return generateSequence(1) { it + 1 }
            .map { n -> if (n == 1) "" else " ($n)" }
            .map { number -> limit(base, MAX_LENGTH - number.length).trim() + number }
            .first { it.lowercase() !in taken }
    }

    /** [name] without what SillyTavern leaves out of a file's name (its `sanitize-filename`). */
    private fun clean(name: String): String = name.replace(NOT_IN_FILE_NAMES, "").trim().trimEnd('.', ' ').takeUnless { RESERVED.matches(it) }.orEmpty()

    /** [text] as a name field takes it: no longer than [MAX_LENGTH], and never half an emoji. */
    fun limit(text: String): String = limit(text, MAX_LENGTH)

    private fun limit(text: String, length: Int): String {
        val cut = text.take(length)
        return if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut
    }

    private fun plain(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()

    private val JSON_ENDING = Regex("\\.json$", RegexOption.IGNORE_CASE)
    private val NOT_IN_FILE_NAMES = Regex("[/?<>\\\\:*|\"\\u0000-\\u001f\\u0080-\\u009f]")

    /** Names Windows keeps for itself, with or without an ending. */
    private val RESERVED = Regex("(con|prn|aux|nul|com[0-9]|lpt[0-9])(\\..*)?", RegexOption.IGNORE_CASE)
    private val ACCENTS = Regex("[\\u0300-\\u036f]")
}
