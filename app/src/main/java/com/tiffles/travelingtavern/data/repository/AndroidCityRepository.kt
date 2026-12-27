package com.tiffles.travelingtavern.data.repository

import android.icu.text.TimeZoneNames
import android.icu.util.TimeZone
import android.icu.util.ULocale
import android.util.Log
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.repository.CityRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject

/** [CityRepository] from Android's own time zone data, in the phone's language. */
class AndroidCityRepository @Inject constructor() : CityRepository {

    override suspend fun cities(): List<City> = withContext(Dispatchers.Default) {
        val locale = Locale.getDefault()
        val names = TimeZoneNames.getInstance(ULocale.forLocale(locale))
        val zones = TimeZone.getAvailableIDs(TimeZone.SystemTimeZoneType.CANONICAL_LOCATION, null, null)
        val zoneCities = zones
            .mapNotNull { zone -> cityOf(zone, names.getExemplarLocationName(zone), locale) }
            .filter { it.country.isNotEmpty() }
        if (zoneCities.size < zones.size) Log.i(TAG, "${zones.size - zoneCities.size} zones without a name or country left out")
        val collator = Collator.getInstance(locale)
        withAddedCities(zoneCities, TimeZone::getCanonicalID)
            .sortedWith(compareBy<City, String>(collator) { it.name }.thenBy(collator) { it.country })
    }

    override suspend fun find(zone: String?, name: String?): City? = withContext(Dispatchers.Default) {
        // An unknown zone has no canonical id. An older or newer spelling becomes the one in the list.
        val id = zone?.let(TimeZone::getCanonicalID) ?: return@withContext null
        val locale = Locale.getDefault()
        val ownName = TimeZoneNames.getInstance(ULocale.forLocale(locale)).getExemplarLocationName(id)
            ?: id.substringAfterLast('/').replace('_', ' ')
        cityOf(id, name ?: ownName, locale)?.copy(isZoneCity = name == null || name == ownName)
    }

    /** Null without a name, or when the app couldn't tell the time there. The country is empty when unknown. */
    private fun cityOf(zone: String, name: String?, locale: Locale): City? {
        if (name.isNullOrEmpty() || runCatching { ZoneId.of(zone) }.isFailure) return null
        // A made-up offset such as GMT+09:00 has no region, and the page doesn't know it either.
        val region = runCatching { TimeZone.getRegion(zone) }.getOrNull() ?: return null
        val country = if (region == WORLD) "" else Locale.Builder().setRegion(region).build().getDisplayCountry(locale)
        return City(zone, name, country, region = region)
    }

    private companion object {
        const val TAG = "AndroidCityRepository"

        /** What Android gives as the region of a zone that belongs to no country. */
        const val WORLD = "001"
    }
}
