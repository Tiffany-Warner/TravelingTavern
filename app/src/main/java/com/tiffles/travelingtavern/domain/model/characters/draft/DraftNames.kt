package com.tiffles.travelingtavern.domain.model.characters.draft

/**
 * The stand-ins for names in a draft's request. SillyTavern fills in macros in everything it sends, with
 * the names of whichever chat is open, and runs the others (`{{setvar::…}}`). So the request carries
 * plain markers instead, which the AI is told to write too.
 */
object DraftNames {

    // SillyTavern still fills in the older <USER>, <BOT> and <CHAR> forms as well.
    private val char = Regex("""\{\{\s*char\s*\}\}|<(?:char|bot|charifnotgroup|group)>""", RegexOption.IGNORE_CASE)
    private val user = Regex("""\{\{\s*user\s*\}\}|<user>""", RegexOption.IGNORE_CASE)
    private val macroStart = Regex("""\{(?=\{)""")
    private val charMarker = Regex("""\[CHAR]""", RegexOption.IGNORE_CASE)
    private val userMarker = Regex("""\[USER]""", RegexOption.IGNORE_CASE)

    /** [text] with the names as markers and every other macro broken up, so SillyTavern leaves it alone. */
    fun toMarkers(text: String): String =
        text.replace(char, "[CHAR]").replace(user, "[USER]").replace(macroStart, "{ ")

    /** [text] with the markers as SillyTavern's own `{{char}}` and `{{user}}`; nothing else is touched. */
    fun fromMarkers(text: String): String =
        text.replace(charMarker, "{{char}}").replace(userMarker, "{{user}}")
}
