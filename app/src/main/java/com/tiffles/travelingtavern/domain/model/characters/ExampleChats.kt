package com.tiffles.travelingtavern.domain.model.characters

/**
 * A character's example chats. SillyTavern keeps them as one text with a `<START>` line before each;
 * the app shows them one by one, without that line.
 */
object ExampleChats {

    /** What a new example starts with. */
    const val STARTING_LINES = "{{user}}: \n{{char}}: "

    private val start = Regex("<START>", RegexOption.IGNORE_CASE)
    private val startingLines = STARTING_LINES.lines().map { it.trim() }

    /**
     * The examples in [text], split where SillyTavern splits it (`parseMesExamples` in 1.19.1):
     * `<START>` in any case; text before the first one is an example too. Empty ones are left out.
     */
    fun split(text: String): List<String> =
        text.replace("\r\n", "\n").split(start).map { it.trim() }.filterNot(::isEmpty)

    /** [examples] as SillyTavern keeps them, without the empty ones. */
    fun join(examples: List<String>): String =
        examples.filterNot(::isEmpty).joinToString("") { "<START>\n${it.trim()}\n" }

    /** Nothing written yet: blank, or still only the [STARTING_LINES]. */
    fun isEmpty(example: String): Boolean =
        example.isBlank() || example.trim().lines().map { it.trim() } == startingLines
}
