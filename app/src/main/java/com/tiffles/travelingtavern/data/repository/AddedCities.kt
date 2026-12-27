package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.domain.model.characters.City

/** Big cities the phone doesn't name, since it knows one city per time zone. By the zone they share. */
internal val ADDED_CITIES: Map<String, List<String>> = mapOf(
    "America/Los_Angeles" to listOf("San Francisco", "San Diego", "Seattle", "Portland", "Las Vegas"),
    "America/New_York" to listOf("Boston", "Philadelphia", "Washington", "Atlanta", "Miami"),
    "America/Chicago" to listOf("Dallas", "Houston", "Austin", "New Orleans", "Minneapolis"),
    "America/Denver" to listOf("Salt Lake City"),
    "America/Toronto" to listOf("Montreal", "Ottawa"),
    "America/Sao_Paulo" to listOf("Rio de Janeiro"),
    "Europe/London" to listOf("Manchester", "Liverpool", "Edinburgh", "Glasgow", "Cardiff"),
    "Europe/Berlin" to listOf("Munich", "Hamburg", "Cologne", "Frankfurt"),
    "Europe/Paris" to listOf("Lyon", "Marseille"),
    "Europe/Madrid" to listOf("Barcelona", "Seville"),
    "Europe/Rome" to listOf("Milan", "Venice", "Florence", "Naples"),
    "Europe/Moscow" to listOf("Saint Petersburg"),
    "Asia/Tokyo" to listOf("Osaka", "Kyoto", "Yokohama", "Sapporo"),
    "Asia/Shanghai" to listOf("Beijing", "Guangzhou", "Shenzhen"),
    "Asia/Kolkata" to listOf("New Delhi", "Mumbai", "Bangalore", "Chennai"),
    "Asia/Seoul" to listOf("Busan"),
    "Australia/Sydney" to listOf("Canberra")
)

/**
 * [zoneCities] and the [ADDED_CITIES], each with the country and the spelling of its zone's own city.
 * [canonicalId] gives the id the phone lists a zone under (`Asia/Calcutta` for `Asia/Kolkata`).
 */
internal fun withAddedCities(zoneCities: List<City>, canonicalId: (String) -> String?): List<City> {
    val byZone = zoneCities.associateBy { it.zone }
    val added = ADDED_CITIES.flatMap { (zone, names) ->
        val own = byZone[canonicalId(zone)] ?: return@flatMap emptyList()
        names.map { own.copy(name = it, isZoneCity = false) }
    }
    // The phone's own city wins, should a later Android name one of these.
    return (zoneCities + added).distinctBy { it.zone to it.name }
}
