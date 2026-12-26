package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.model.foldForCompare

/**
 * Finds [cities] by the start of any word in the city or its country, ignoring capitals and accents. A country is
 * also found by its other names ([countryAliases]), such as USA.
 */
class CitySearch(val cities: List<City>) {

    private class Entry(val city: City) {
        private val names = wordsIn("${city.name} ${city.country}")
        private val aliases = wordsIn(city.countryAliases())

        /** Another name counts from its fourth letter on, or as a whole: "bri" is still only Brisbane's start. */
        fun hasWordFrom(start: String): Boolean = names.any { it.startsWith(start) } ||
            aliases.any { it == start || (start.length >= ALIAS_START_LENGTH && it.startsWith(start)) }
    }

    private val entries = cities.map(::Entry)

    /** The cities where every word of [query] starts a word, in the list's order; null when it has no word. */
    fun find(query: String): List<City>? {
        val wanted = wordsIn(query).ifEmpty { return null }
        return entries.filter { entry -> wanted.all(entry::hasWordFrom) }.map { it.city }
    }

    private companion object {
        /** St. John's is found by "johns" too. */
        val APOSTROPHES = Regex("['’]")
        val BETWEEN_WORDS = Regex("[^\\p{L}\\p{M}\\p{N}]+")

        /** "U.S." and "u.k" are one word. */
        val INITIALS = Regex("(?<!\\p{L})(?:\\p{L}\\.)+\\p{L}(?!\\p{L})")
        const val ALIAS_START_LENGTH = 4

        fun wordsIn(text: String): List<String> = text.foldForCompare()
            .replace(APOSTROPHES, "")
            .replace(INITIALS) { it.value.replace(".", "") }
            .split(BETWEEN_WORDS)
            .filter { it.isNotEmpty() }
    }
}
