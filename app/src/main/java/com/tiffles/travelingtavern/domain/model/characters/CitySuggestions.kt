package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.model.withoutAccents

/** More would push the list of all cities off the screen. */
private const val MAX_SUGGESTIONS = 3

/** A German village inside Switzerland, always on Berlin's time: Germany has one time zone all the same. */
private const val BUSINGEN = "Europe/Busingen"

/** Their cities are called Christmas, Easter, Midway, Oral, Resolute, Reunion and Wake: seldom places in a description. */
private val ZONES_NAMED_LIKE_WORDS = setOf(
    "Indian/Christmas", "Pacific/Easter", "Pacific/Midway", "Asia/Oral", "America/Resolute", "Indian/Reunion", "Pacific/Wake"
)

/** Longer names with a place of the list inside, which they don't mean: "New Jersey" isn't Jersey. */
private val OTHER_PLACES = listOf("New Jersey", "Northern Ireland", "Papua New Guinea")

/** Research stations, called Casey, Davis or Troll. */
private const val ANTARCTICA = "Antarctica/"

/**
 * The cities named in [about], a character's own text: at most three, in the order they appear there. A name
 * counts as a whole word with the same capitals, with or without its accents. A country counts for its zone's own
 * city when it has a single time zone and no city in it is named too: "Osaka, Japan" is Osaka alone. A name that is
 * also in [characterName] is left out, since it is most likely the character's.
 */
fun suggestCities(cities: List<City>, about: String, characterName: String): List<City> {
    val text = about.withoutAccents()
    val ownName = characterName.withoutAccents()
    fun matchesOf(places: Map<String, City>): List<Match> = places.mapKeys { it.key.withoutAccents() }
        .filterKeys { ownName.findWord(it, ignoreCase = true).none() }
        .flatMap { (name, city) -> text.findWord(name).map { start -> Match(start, start + name.length, city) } }

    val named = matchesOf(cities.filterNot { it.isNamedLikeAWord() }.groupBy { it.name }.mapValues { it.value.first() })
    val countriesOfNamed = named.mapNotNull { it.city?.country }.toSet()
    val others = OTHER_PLACES.flatMap { name -> text.findWord(name).map { Match(it, it + name.length, city = null) } }
    val matches = (named + matchesOf(oneZoneCountries(cities) - countriesOfNamed) + others)
        // The longest name first, so "Equatorial Guinea" isn't read as "Guinea".
        .sortedWith(compareBy<Match> { it.start }.thenByDescending { it.end })
    val found = LinkedHashSet<City>()
    var end = 0
    for (match in matches) {
        if (match.start < end) continue
        end = match.end
        found += match.city ?: continue
        if (found.size == MAX_SUGGESTIONS) break
    }
    return found.toList()
}

private data class Match(val start: Int, val end: Int, val city: City?)

private fun City.isNamedLikeAWord(): Boolean = zone in ZONES_NAMED_LIKE_WORDS || zone.startsWith(ANTARCTICA)

/** Each country with one time zone, and the city the phone names for that zone. Réunion is a word as a country too. */
private fun oneZoneCountries(cities: List<City>): Map<String, City> =
    cities.filter { it.isZoneCity && it.zone != BUSINGEN }.groupBy { it.country }.filterValues { it.size == 1 }.mapValues { it.value.single() }
        .filterNot { (country, city) -> country == city.name && city.isNamedLikeAWord() }

/** Where [word] stands in this text on its own, not as a part of a longer word. */
private fun String.findWord(word: String, ignoreCase: Boolean = false): Sequence<Int> =
    generateSequence(indexOf(word, ignoreCase = ignoreCase)) { indexOf(word, it + 1, ignoreCase) }
        .takeWhile { it >= 0 }
        .filter { start -> !isInWord(start - 1) && !isInWord(start + word.length) }

private fun String.isInWord(index: Int): Boolean = getOrNull(index)?.isLetterOrDigit() == true
