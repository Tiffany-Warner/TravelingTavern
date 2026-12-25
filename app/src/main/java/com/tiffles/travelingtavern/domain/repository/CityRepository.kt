package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.characters.City

/** The cities a character can live in, as the phone knows them. Nothing here uses the network. */
interface CityRepository {

    /** Every city, sorted by name. */
    suspend fun cities(): List<City>

    /**
     * The city saved as [zone] and [name], also when it isn't in the list; the zone's own city when [name] is
     * null. Null when [zone] is null or one the phone doesn't know.
     */
    suspend fun find(zone: String?, name: String?): City?
}
