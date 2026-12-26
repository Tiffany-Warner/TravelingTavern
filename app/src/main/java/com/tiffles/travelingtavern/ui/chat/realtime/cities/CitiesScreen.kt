package com.tiffles.travelingtavern.ui.chat.realtime.cities

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.model.characters.Country
import com.tiffles.travelingtavern.domain.model.characters.RealTime
import com.tiffles.travelingtavern.domain.model.characters.citiesByCountry
import com.tiffles.travelingtavern.domain.model.characters.countryKey
import com.tiffles.travelingtavern.ui.chat.realtime.RealTimeProblem
import com.tiffles.travelingtavern.ui.chat.realtime.RealTimeUiState
import com.tiffles.travelingtavern.ui.chat.realtime.RealTimeViewModel
import com.tiffles.travelingtavern.ui.chat.realtime.cities.components.CityRow
import com.tiffles.travelingtavern.ui.chat.realtime.cities.components.CountryRow
import com.tiffles.travelingtavern.ui.chat.realtime.components.ProblemLine
import com.tiffles.travelingtavern.ui.chat.realtime.rememberMinuteClock
import com.tiffles.travelingtavern.ui.chat.realtime.rememberPhoneTimeFormat
import com.tiffles.travelingtavern.ui.chat.realtime.timeAt
import com.tiffles.travelingtavern.ui.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.components.SheetMessage
import com.tiffles.travelingtavern.ui.components.SheetSearchField
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Where does … live?: the cities behind the Real time sheet. [realTime] is that sheet's, which has the setting
 * and saves what is picked here; the screen closes once that is done.
 */
@Composable
fun CitiesScreen(onBack: () -> Unit, realTime: RealTimeViewModel, viewModel: CitiesViewModel = hiltViewModel()) {
    val sheet by realTime.uiState.collectAsStateWithLifecycle()
    val cities by viewModel.uiState.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val now by rememberMinuteClock()
    val close by rememberUpdatedState(onBack)
    LaunchedEffect(realTime) {
        realTime.onHomeListShown()
        realTime.homeSaved.collect { close() }
    }
    val about = sheet.setting?.about
    LaunchedEffect(sheet.characterName, about) { if (about != null) viewModel.onCharacterRead(sheet.characterName, about) }
    LaunchedEffect(sheet.setting != null) { if (sheet.setting != null) viewModel.onHomeRead(sheet.home) }
    CitiesContent(
        sheet = sheet,
        cities = cities,
        query = query,
        now = now,
        onBack = onBack,
        onQueryChange = viewModel::setQuery,
        onToggleCountry = viewModel::toggleCountry,
        onPick = realTime::setHome
    )
}

/** The screen at [now], the user's own time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CitiesContent(
    sheet: RealTimeUiState,
    cities: CitiesUiState,
    query: String,
    now: ZonedDateTime,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleCountry: (String) -> Unit,
    onPick: (City?) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    // The name can still be on its way after Android closed the app.
                    if (sheet.characterName.isNotEmpty()) {
                        Text(stringResource(R.string.cities_title, sheet.characterName), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).imePadding().fillMaxSize()) {
            when {
                sheet.problem == RealTimeProblem.LoadFailed -> SheetMessage(stringResource(R.string.real_time_load_failed), Modifier.padding(16.dp))
                sheet.setting?.isNewer == true -> SheetMessage(stringResource(R.string.real_time_newer), Modifier.padding(16.dp))
                sheet.setting == null || cities.countries == null || cities.suggested == null ->
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                else -> Column {
                    SheetSearchField(
                        query = query,
                        onQueryChange = onQueryChange,
                        placeholder = stringResource(R.string.cities_search),
                        clearLabel = stringResource(R.string.cities_search_clear)
                    )
                    sheet.problem?.let { ProblemLine(it) }
                    CityList(sheet, cities, now, onToggleCountry, onPick)
                }
            }
            // Over the list, so nothing moves under the finger.
            if (sheet.isSaving) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

/** What the search finds, or the groups: the user's own time, the cities the character's text names, and all by country. */
@Composable
private fun CityList(
    sheet: RealTimeUiState,
    cities: CitiesUiState,
    now: ZonedDateTime,
    onToggleCountry: (String) -> Unit,
    onPick: (City?) -> Unit
) {
    val format = rememberPhoneTimeFormat(now)
    // Other results start at the top, not where the ones before were scrolled to.
    val listState = rememberSaveable(cities.found, saver = LazyListState.Saver) { LazyListState() }
    val cityRow: @Composable (City, String, String, Boolean) -> Unit = { city, name, detail, isInCountry ->
        CityRow(
            name = name,
            detail = detail,
            time = format.timeInList(city.timeAt(now), now),
            selected = sheet.isHome(city),
            enabled = !sheet.isSaving,
            onClick = { onPick(city) },
            isInCountry = isInCountry
        )
    }
    fun LazyListScope.rows(group: String, cities: List<City>) =
        items(cities, key = { it.rowKey(group) }) { cityRow(it, it.name, it.country, false) }
    if (cities.found?.isEmpty() == true) {
        SheetMessage(
            text = stringResource(R.string.cities_no_match),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
            textAlign = TextAlign.Center
        )
        return
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        if (cities.found != null) {
            rows("found", cities.found)
            return@LazyColumn
        }
        item(key = "same") {
            CityRow(
                name = stringResource(R.string.real_time_same_time),
                detail = stringResource(R.string.real_time_same_time_detail),
                time = format.time(now),
                selected = sheet.isHome(null),
                enabled = !sheet.isSaving,
                onClick = { onPick(null) }
            )
        }
        if (!cities.suggested.isNullOrEmpty()) {
            item(key = "suggestedHeader") { SettingsGroupHeader(stringResource(R.string.cities_suggested)) }
            rows("suggested", cities.suggested)
        }
        item(key = "countriesHeader") { SettingsGroupHeader(stringResource(R.string.cities_countries)) }
        cities.countries.orEmpty().forEach { country ->
            val only = country.cities.singleOrNull()
            when {
                country.name.isEmpty() -> rows("country", country.cities)
                only != null -> item(key = only.rowKey("country")) { cityRow(only, country.name, only.name, false) }
                else -> country(country, sheet, isOpen = country.key in cities.open, onToggleCountry) { cityRow(it, it.name, "", true) }
            }
        }
    }
}

/** A [country] with several cities, and those below it while it [isOpen]. */
private fun LazyListScope.country(
    country: Country,
    sheet: RealTimeUiState,
    isOpen: Boolean,
    onToggle: (String) -> Unit,
    cityRow: @Composable (City) -> Unit
) {
    item(key = "country/${country.key}") {
        CountryRow(
            name = country.name,
            cityCount = country.cities.size,
            isOpen = isOpen,
            isHome = sheet.home?.countryKey == country.key,
            enabled = !sheet.isSaving,
            onToggle = { onToggle(country.key) }
        )
    }
    if (isOpen) items(country.cities, key = { it.rowKey("country") }) { cityRow(it) }
}

private fun City.rowKey(group: String) = "$group/$zone/$name"

private val previewCities = listOf(City("Africa/Accra", "Accra", "Ghana"), City("Asia/Tokyo", "Osaka", "Japan"), City("Asia/Tokyo", "Tokyo", "Japan"))

@Composable
private fun CitiesPreview(query: String, found: List<City>?) {
    TravelingTavernTheme {
        CitiesContent(
            sheet = RealTimeUiState(characterName = "Haru", setting = RealTime(isOn = true, zone = "Asia/Tokyo", city = "Tokyo"), home = previewCities[2]),
            cities = CitiesUiState(countries = citiesByCountry(previewCities), open = setOf("Japan"), suggested = previewCities.takeLast(1), found = found),
            query = query,
            now = ZonedDateTime.of(2026, 12, 24, 8, 12, 0, 0, ZoneId.of("America/Los_Angeles")),
            onBack = {},
            onQueryChange = {},
            onToggleCountry = {},
            onPick = {}
        )
    }
}

@Preview(name = "Cities · light", showBackground = true)
@Preview(name = "Cities · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CitiesListPreview() = CitiesPreview(query = "", found = null)

@Preview(name = "Cities · no match", showBackground = true)
@Composable
private fun CitiesNoMatchPreview() = CitiesPreview(query = "Riverdale", found = emptyList())
