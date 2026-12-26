package com.tiffles.travelingtavern.domain.model.characters

/**
 * Short and other names people type for a country, by its [City.region]. In English on every phone; the country's
 * name in the phone's language is [City.country].
 */
private val COUNTRY_ALIASES = mapOf(
    "AE" to "UAE",
    "CI" to "Ivory Coast",
    "CZ" to "Czech Republic",
    "GB" to "UK Great Britain",
    "NL" to "Holland",
    "NZ" to "NZ",
    "TR" to "Turkey",
    "US" to "US USA United States of America"
)

private const val UNITED_KINGDOM = "GB"

/** The cities in the list that are in the United Kingdom but not in England. */
private val UK_CITIES_OUTSIDE_ENGLAND = mapOf(
    "Cardiff" to "Wales",
    "Edinburgh" to "Scotland",
    "Glasgow" to "Scotland"
)

/** The words of the other names for this city's country, and in the United Kingdom of the part it is in. Empty for most. */
internal fun City.countryAliases(): String {
    val aliases = COUNTRY_ALIASES[region].orEmpty()
    return if (region == UNITED_KINGDOM) "$aliases ${UK_CITIES_OUTSIDE_ENGLAND[name] ?: "England"}" else aliases
}
