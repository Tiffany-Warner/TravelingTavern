package com.tiffles.travelingtavern.domain.model

/**
 * How SillyTavern splits typed lorebook keywords, so a keyword list typed on the phone gives the same
 * keywords as the desktop's keyword field.
 *
 * Ported from SillyTavern's `public/scripts/world-info.js` (1.19.1, AGPL-3.0): `customTokenizer`,
 * `splitKeywordsAndRegexes` and `parseRegexFromString`. A comma ends a keyword, except between an
 * unescaped opening `/` and its closing `/`, so a regex keyword such as `/a,b/i` stays whole. A
 * finished token that starts with `/` but isn't a valid regex is split on its commas after all.
 *
 * One difference: after each token SillyTavern's loop resumes one character late, so the first
 * character of the rest (in a pasted text) is never checked. Here every character is checked, so a
 * doubled comma never leaves a keyword that starts with a comma.
 *
 * One addition: a regex token's flags are lowercased before it is checked, since JavaScript's flags
 * are only lowercase and a phone keyboard can capitalise them (`/abc/I` is kept as `/abc/i`).
 */
object LorebookKeywords {

    /** The keywords a comma has finished in [input], and the [rest] still being typed. */
    data class Tokens(val keywords: List<String>, val rest: String)

    /**
     * Takes off the keywords that a comma has finished; the text after the last such comma is
     * [Tokens.rest], left as typed. Empty tokens are skipped.
     */
    fun takeFinished(input: String): Tokens {
        val keywords = mutableListOf<String>()
        var rest = input
        var insideRegex = false
        var regexClosed = false
        var i = 0
        while (i < rest.length) {
            val char = rest[i]
            if (char == '/' && (i == 0 || rest[i - 1] != '\\')) {
                if (!insideRegex) insideRegex = true else if (!regexClosed) regexClosed = true
            }
            if (char == ',' && !(insideRegex && !regexClosed)) {
                keywords += tokenKeywords(rest.substring(0, i).trim())
                rest = rest.substring(i + 1)
                insideRegex = false
                regexClosed = false
                i = 0
                continue
            }
            i++
        }
        return Tokens(keywords.filter { it.isNotEmpty() }, rest)
    }

    /** Every keyword in [input], the unfinished rest included, as SillyTavern saves a typed list. */
    fun split(input: String): List<String> {
        val (keywords, rest) = takeFinished(input)
        val last = rest.trim()
        return if (last.isEmpty()) keywords else keywords + (asRegex(last) ?: last)
    }

    /**
     * [keywords] as one line, in order, joined with ", ", as SillyTavern's keyword field shows them.
     * [split] of the line gives the list back, regex keywords with commas included (`/a,b/i` stays
     * whole), so a copied line pastes back into the app or SillyTavern as the same keywords. Not for
     * a plain keyword with a lone `/` (`and/or`): it holds the comma after it, as SillyTavern does.
     */
    fun join(keywords: List<String>): String = keywords.joinToString(", ")

    /**
     * [existing] plus those of [added] that are new: empty ones and duplicates (case ignored, also
     * within [added]) are skipped.
     */
    fun merge(existing: List<String>, added: List<String>): List<String> {
        val seen = existing.mapTo(mutableSetOf()) { it.lowercase() }
        return existing + added.map { it.trim() }.filter { it.isNotEmpty() && seen.add(it.lowercase()) }
    }

    /**
     * True for a keyword SillyTavern reads as a regex: `/pattern/flags`, no unescaped `/` inside,
     * no flag twice (JavaScript refuses `ii`), and a pattern that compiles. Compiled with the JVM's
     * regex engine, which accepts nearly all of what JavaScript's does.
     */
    fun isRegex(keyword: String): Boolean {
        val match = REGEX_KEYWORD.matchEntire(keyword) ?: return false
        val (pattern, flags) = match.destructured
        if (flags.toSet().size != flags.length) return false
        if (UNESCAPED_SLASH.containsMatchIn(pattern)) return false
        return runCatching { Regex(pattern.replaceFirst("\\/", "/")) }.isSuccess
    }

    private fun tokenKeywords(token: String): List<String> = when {
        token.isEmpty() -> emptyList()
        token.startsWith('/') -> asRegex(token)?.let(::listOf) ?: token.split(',').map { it.trim() }
        else -> listOf(token)
    }

    /** [token] with the flags after its closing `/` lowercased, if that makes it a regex; else null. */
    private fun asRegex(token: String): String? {
        val closing = token.lastIndexOf('/')
        if (!token.startsWith('/') || closing <= 0) return null
        val lowered = token.substring(0, closing) + token.substring(closing).lowercase()
        return lowered.takeIf { isRegex(it) }
    }

    private val REGEX_KEYWORD = Regex("""/([\s\S]+?)/([gimsuy]*)""")
    private val UNESCAPED_SLASH = Regex("""(^|[^\\])/""")
}
