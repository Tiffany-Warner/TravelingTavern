package com.tiffles.travelingtavern.domain.model.characters

/**
 * A place a character can live in: its time [zone] (`Asia/Tokyo`), its [name] and its [country], both in the
 * phone's language. [isZoneCity]: the one city the phone itself names for the zone; the app adds more big ones.
 * [region]: the country's two-letter code (`JP`), the same in every language; empty when unknown.
 */
data class City(
    val zone: String,
    val name: String,
    val country: String,
    val isZoneCity: Boolean = true,
    val region: String = ""
) {

    /** The same choice: cities can share a zone, so Osaka isn't Tokyo. */
    fun isSamePlace(other: City?): Boolean = other != null && zone == other.zone && name == other.name
}
