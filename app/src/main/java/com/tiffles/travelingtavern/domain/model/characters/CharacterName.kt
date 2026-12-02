package com.tiffles.travelingtavern.domain.model.characters

/**
 * The name SillyTavern saves for a new character. `/char-create` trims it, then the server runs
 * it through `sanitize-filename` 1.6.3 with an empty replacement (`POST /api/characters/create`),
 * which removes characters from the name itself, not only from the file name. See the 1.10
 * spec's Notes.
 */
object CharacterName {

    private val illegal = Regex("""[/?<>\\:*|"]""")
    private val control = Regex("[\u0000-\u001f\u0080-\u009f]")
    private val dotsOnly = Regex("""^\.+$""")
    private val windowsReserved = Regex("""^(con|prn|aux|nul|com[0-9]|lpt[0-9])(\..*)?$""", RegexOption.IGNORE_CASE)
    private val trailingDotsAndSpaces = Regex("""[. ]+$""")
    private const val MAX_BYTES = 255

    /** [name] as SillyTavern will save it; empty if nothing is left. */
    fun clean(name: String): String {
        val cleaned = name.trim()
            .replace(illegal, "")
            .replace(control, "")
            .replace(dotsOnly, "")
            .replace(windowsReserved, "")
            .replace(trailingDotsAndSpaces, "")
        return truncateUtf8(cleaned)
    }

    /** True when SillyTavern keeps at least one character of [name]. */
    fun isUsable(name: String): Boolean = clean(name).isNotEmpty()

    /**
     * The saved name when it differs from [name] by more than the outer spaces (for the "Will be
     * saved as" hint); null when it doesn't, or when nothing would be left.
     */
    fun savedAs(name: String): String? = clean(name).takeIf { it.isNotEmpty() && it != name.trim() }

    /** Like `truncate-utf8-bytes`: at most [MAX_BYTES] UTF-8 bytes, never half a character. */
    private fun truncateUtf8(text: String): String {
        if (text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) return text
        var bytes = 0
        var end = 0
        while (end < text.length) {
            val next = text.offsetByCodePoints(end, 1)
            val size = text.substring(end, next).toByteArray(Charsets.UTF_8).size
            if (bytes + size > MAX_BYTES) break
            bytes += size
            end = next
        }
        return text.substring(0, end)
    }
}
