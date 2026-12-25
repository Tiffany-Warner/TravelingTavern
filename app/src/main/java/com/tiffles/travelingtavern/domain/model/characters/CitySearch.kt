package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.model.foldForCompare

/** Finds [cities] by the start of any word in the city or its country, ignoring capitals and accents. */
class CitySearch(val cities: List<City>) {

    private val words: List<Pair<City, List<String>>> = cities.map { it to wordsIn("${it.name} ${it.country}") }

    /** The cities where every word of [query] starts a word, in the list's order; null when it has no word. */
    fun find(query: String): List<City>? {
        val wanted = wordsIn(query).ifEmpty { return null }
        return words.filter { (_, words) -> wanted.all { start -> words.any { it.startsWith(start) } } }.map { it.first }
    }

    private fun wordsIn(text: String): List<String> =
        text.foldForCompare().replace(APOSTROPHES, "").split(BETWEEN_WORDS).filter { it.isNotEmpty() }

    private companion object {
        /** St. John's is found by "johns" too. */
        val APOSTROPHES = Regex("['’]")
        val BETWEEN_WORDS = Regex("[^\\p{L}\\p{M}\\p{N}]+")
    }
}
