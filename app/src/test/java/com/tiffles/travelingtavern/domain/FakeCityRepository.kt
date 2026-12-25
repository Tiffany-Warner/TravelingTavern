package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.repository.CityRepository
import kotlinx.coroutines.CompletableDeferred

/** A [CityRepository] with a short fixed list. A zone outside the list is unknown, as `Mars/Olympus` is to a phone. */
class FakeCityRepository(private val list: List<City> = SOME_CITIES) : CityRepository {
    var gate: CompletableDeferred<Unit>? = null
    var fails = false
    var reads = 0

    override suspend fun cities(): List<City> {
        reads++
        gate?.await()
        if (fails) error("no time zone data")
        return list
    }

    override suspend fun find(zone: String?, name: String?): City? {
        val own = list.find { it.zone == zone && it.isZoneCity } ?: return null
        return if (name == null || name == own.name) own else own.copy(name = name, isZoneCity = false)
    }
}

val TOKYO = City("Asia/Tokyo", "Tokyo", "Japan")
val OSAKA = City("Asia/Tokyo", "Osaka", "Japan", isZoneCity = false)
val NEW_YORK = City("America/New_York", "New York", "United States")
val SAO_PAULO = City("America/Sao_Paulo", "São Paulo", "Brazil")

/** Sorted by name, as the phone gives them. */
val SOME_CITIES = listOf(
    City("Australia/Adelaide", "Adelaide", "Australia"),
    City("Africa/Conakry", "Conakry", "Guinea"),
    City("America/Los_Angeles", "Los Angeles", "United States"),
    City("Africa/Malabo", "Malabo", "Equatorial Guinea"),
    NEW_YORK,
    OSAKA,
    City("Europe/Paris", "Paris", "France"),
    SAO_PAULO,
    City("Asia/Singapore", "Singapore", "Singapore"),
    City("America/St_Johns", "St. John’s", "Canada"),
    City("Australia/Sydney", "Sydney", "Australia"),
    TOKYO,
    City("America/Toronto", "Toronto", "Canada"),
    City("Europe/Vienna", "Vienna", "Austria")
)
