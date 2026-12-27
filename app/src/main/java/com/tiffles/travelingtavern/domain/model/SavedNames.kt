package com.tiffles.travelingtavern.domain.model

/** Names that SillyTavern saves things under: each is the name of a file on the server. */
object SavedNames {
    const val MAX_LENGTH = 100

    /** [name] without what SillyTavern leaves out of a file's name (its `sanitize-filename`); empty when nothing is left. */
    fun clean(name: String): String = name.replace(NOT_IN_FILE_NAMES, "").trim().trimEnd('.', ' ').takeUnless { RESERVED.matches(it) }.orEmpty()

    /** [text] as a name field takes it: no longer than [MAX_LENGTH], and never half an emoji. */
    fun limit(text: String): String = limit(text, MAX_LENGTH)

    /** [base], or with " (2)", " (3)" … when it [isTaken]. */
    fun free(base: String, isTaken: (String) -> Boolean): String = generateSequence(1) { it + 1 }
        .map { n -> if (n == 1) "" else " ($n)" }
        .map { number -> limit(base, MAX_LENGTH - number.length).trim() + number }
        .first { !isTaken(it) }

    private fun limit(text: String, length: Int): String {
        val cut = text.take(length)
        return if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut
    }

    private val NOT_IN_FILE_NAMES = Regex("[/?<>\\\\:*|\"\\u0000-\\u001f\\u0080-\\u009f]")

    /** Names Windows keeps for itself, with or without an ending. */
    private val RESERVED = Regex("(con|prn|aux|nul|com[0-9]|lpt[0-9])(\\..*)?", RegexOption.IGNORE_CASE)
}
