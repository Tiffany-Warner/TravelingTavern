package com.tiffles.travelingtavern.domain.model.characters

import java.text.Collator

/**
 * A country's [name], in the phone's language, with its [cities]. The [key] tells it apart. The name is empty for
 * places without a country.
 */
data class Country(val key: String, val name: String, val cities: List<City>)

/** What [Country.key] is for this city's country. */
val City.countryKey: String get() = region.ifEmpty { country }

/**
 * [cities] by country, their order kept. The countries are in [order], by default as the phone's language sorts;
 * the places without one come last.
 */
fun citiesByCountry(cities: List<City>, order: Comparator<in String> = Collator.getInstance()): List<Country> =
    cities.groupBy { it.countryKey }
        .map { (key, ofCountry) -> Country(key, ofCountry.first().country, ofCountry) }
        .sortedWith(compareBy<Country> { it.name.isEmpty() }.thenComparing(Country::name, order))
