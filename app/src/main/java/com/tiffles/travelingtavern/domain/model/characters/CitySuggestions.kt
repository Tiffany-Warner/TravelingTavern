package com.tiffles.travelingtavern.domain.model.characters

/** More would push the list of all cities off the screen. */
private const val MAX_SUGGESTIONS = 3

/**
 * The cities named in [about], a character's own text: at most three, in the order they appear there. A name
 * counts as a whole word with the same capitals. A country counts for its only city when it has a single time zone. A
 * name that is also in [characterName] is left out, since it is most likely the character's.
 */
fun suggestCities(cities: List<City>, about: String, characterName: String): List<City> {
    val named = cities.groupBy { it.name }.mapValues { it.value.first() }
    val matches = (oneZoneCountries(cities) + named)
        .filterKeys { characterName.findWord(it, ignoreCase = true).none() }
        .flatMap { (name, city) -> about.findWord(name).map { start -> Match(start, start + name.length, city) } }
        // The longest name first, so "Equatorial Guinea" isn't read as "Guinea".
        .sortedWith(compareBy<Match> { it.start }.thenByDescending { it.end })
    val found = LinkedHashSet<City>()
    var end = 0
    for (match in matches) {
        if (match.start < end) continue
        end = match.end
        found += match.city
        if (found.size == MAX_SUGGESTIONS) break
    }
    return found.toList()
}

private data class Match(val start: Int, val end: Int, val city: City)

/** Each country with one time zone, and the city the phone names for that zone. */
private fun oneZoneCountries(cities: List<City>): Map<String, City> =
    cities.filter { it.isZoneCity }.groupBy { it.country }.filterValues { it.size == 1 }.mapValues { it.value.single() }

/** Where [word] stands in this text on its own, not as a part of a longer word. */
private fun String.findWord(word: String, ignoreCase: Boolean = false): Sequence<Int> =
    generateSequence(indexOf(word, ignoreCase = ignoreCase)) { indexOf(word, it + 1, ignoreCase) }
        .takeWhile { it >= 0 }
        .filter { start -> !isInWord(start - 1) && !isInWord(start + word.length) }

private fun String.isInWord(index: Int): Boolean = getOrNull(index)?.isLetterOrDigit() == true
