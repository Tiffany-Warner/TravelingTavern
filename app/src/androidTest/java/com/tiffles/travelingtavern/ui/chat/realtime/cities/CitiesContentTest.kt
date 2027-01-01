package com.tiffles.travelingtavern.ui.chat.realtime.cities

import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.model.characters.RealTime
import com.tiffles.travelingtavern.domain.model.characters.citiesByCountry
import com.tiffles.travelingtavern.ui.chat.realtime.RealTimeProblem
import com.tiffles.travelingtavern.ui.chat.realtime.RealTimeUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class CitiesContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = ZonedDateTime.of(2026, 12, 24, 8, 12, 0, 0, ZoneId.of("America/Los_Angeles"))
    private val accra = City("Africa/Accra", "Accra", "Ghana")
    private val osaka = City("Asia/Tokyo", "Osaka", "Japan", isZoneCity = false)
    private val tokyo = City("Asia/Tokyo", "Tokyo", "Japan")
    private val all = listOf(accra, osaka, tokyo)
    private val calls = mutableListOf<String>()

    private fun show(sheet: RealTimeUiState = inTokyo(), cities: CitiesUiState = groups(), query: String = "", fontScale: Float = 1f) =
        composeRule.setContent {
            val english = Configuration(LocalConfiguration.current).apply { setLocale(Locale.US) }
            TravelingTavernTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalConfiguration provides english) {
                    CitiesContent(
                        sheet = sheet.copy(characterName = "Haru"),
                        cities = cities,
                        query = query,
                        now = now,
                        onBack = { calls += "back" },
                        onQueryChange = { calls += "query=$it" },
                        onToggleCountry = { calls += "toggle=$it" },
                        onPick = { calls += "pick=${it?.name}" }
                    )
                }
            }
        }

    private fun groups(open: Set<String> = setOf("Japan"), suggested: List<City> = emptyList(), found: List<City>? = null) =
        CitiesUiState(countries = citiesByCountry(all), open = open, suggested = suggested, found = found)

    private fun inTokyo(isSaving: Boolean = false, problem: RealTimeProblem? = null) = RealTimeUiState(
        setting = RealTime(isOn = true, zone = "Asia/Tokyo", city = "Tokyo"), home = tokyo, isSaving = isSaving, problem = problem
    )

    private fun string(id: Int, vararg args: Any) = context.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(string(id, *args))
    private fun country(name: String) = composeRule.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    private fun row(name: String) = composeRule.onNode(hasText(name) and isSelectable())
    private val sameTime get() = row(string(R.string.real_time_same_time))

    /** [expected] as one of the node's texts; Android may put a narrow space before AM. */
    private fun showsText(expected: String) = SemanticsMatcher("shows '$expected'") { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.replace('\u202F', ' ') == expected }
    }

    @Test
    fun noSuggestions_theirTimeAndTheCountries_withTheCurrentCitySelected() {
        show()
        text(R.string.cities_title, "Haru").assertIsDisplayed()
        text(R.string.cities_suggested).assertDoesNotExist()
        text(R.string.cities_countries).assertIsDisplayed()
        sameTime.assertIsNotSelected()
        row("Osaka").assertIsNotSelected()
        row("Tokyo").assertIsSelected()
        val is24Hour = DateFormat.is24HourFormat(context)
        row("Tokyo").assert(showsText(if (is24Hour) "Fri 01:12" else "Fri 1:12 AM"))
        row("Accra").assert(showsText(if (is24Hour) "16:12" else "4:12 PM"))
        row("Accra").performClick()
        sameTime.performClick()
        assertEquals(listOf("pick=Accra", "pick=null"), calls)
    }

    @Test
    fun suggestions_haveTheirOwnGroup_andStayUnderTheirCountry() {
        show(sheet = RealTimeUiState(setting = RealTime(isOn = true)), cities = groups(suggested = listOf(osaka)))
        text(R.string.cities_suggested).assertIsDisplayed()
        composeRule.onAllNodes(hasText("Osaka") and isSelectable()).assertCountEquals(2)
        sameTime.assertIsSelected()
    }

    @Test
    fun aCountry_opensAndCloses_whereItIs() {
        var open by mutableStateOf(emptySet<String>())
        composeRule.setContent {
            TravelingTavernTheme {
                CitiesContent(
                    inTokyo().copy(characterName = "Haru"), groups(open), query = "", now = now, onBack = {}, onQueryChange = {},
                    onToggleCountry = { open = if (it in open) open - it else open + it }, onPick = {}
                )
            }
        }
        row("Tokyo").assertDoesNotExist()
        val top = country("Japan").getUnclippedBoundsInRoot().top
        country("Japan").assert(isSelected()).assert(hasText("2", substring = true)).assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)).performClick()
        row("Osaka").assertIsDisplayed()
        row("Tokyo").assertIsSelected()
        country("Japan").assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))
        assertEquals(top, country("Japan").getUnclippedBoundsInRoot().top)
        country("Japan").performClick()
        row("Tokyo").assertDoesNotExist()
    }

    @Test
    fun aCountryWithOneCity_isPickedAtOnce() {
        show()
        country("Ghana").assertDoesNotExist()
        row("Ghana").assert(hasText("Accra")).performClick()
        assertEquals(listOf("pick=Accra"), calls)
    }

    @Test
    fun aPlaceWithoutACountry_isAPlainRowAtTheEnd() {
        show(cities = groups().copy(countries = citiesByCountry(all + City("Etc/UTC", "Nowhere", ""))))
        row("Nowhere").performClick()
        assertEquals(listOf("pick=Nowhere"), calls)
    }

    @Test
    fun searching_onlyTheMatches_andTheFieldCanBeCleared() {
        show(cities = groups(suggested = listOf(osaka), found = listOf(osaka, tokyo)), query = "jap")
        sameTime.assertDoesNotExist()
        listOf(R.string.cities_suggested, R.string.cities_countries, R.string.cities_no_match).forEach { text(it).assertDoesNotExist() }
        row("Accra").assertDoesNotExist()
        row("Osaka").performClick()
        composeRule.onNodeWithContentDescription(string(R.string.cities_search_clear)).performClick()
        assertEquals(listOf("pick=Osaka", "query="), calls)
    }

    @Test
    fun typing_reachesTheSearch() {
        show()
        composeRule.onNodeWithContentDescription(string(R.string.cities_search_clear)).assertDoesNotExist()
        text(R.string.cities_search).performTextInput("to")
        assertEquals(listOf("query=to"), calls)
    }

    @Test
    fun otherResults_startAtTheTop() {
        val many = (10..90).map { City("Asia/Tokyo", "City $it", "Japan", isZoneCity = false) }
        var cities by mutableStateOf(CitiesUiState(countries = citiesByCountry(many), open = setOf("Japan"), suggested = emptyList()))
        composeRule.setContent {
            TravelingTavernTheme {
                CitiesContent(inTokyo().copy(characterName = "Haru"), cities, query = "", now = now, onBack = {}, onQueryChange = {}, onToggleCountry = {}, onPick = {})
            }
        }
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("City 60"))
        cities = cities.copy(found = many.drop(50))
        row("City 60").assertIsDisplayed()
        cities = cities.copy(found = many.drop(20))
        row("City 30").assertIsDisplayed()
    }

    @Test
    fun noMatch_saysWhatToTry() {
        show(cities = groups(found = emptyList()), query = "Riverdale")
        text(R.string.cities_no_match).assertIsDisplayed()
        sameTime.assertDoesNotExist()
    }

    @Test
    fun saving_noRowCanBeTapped() {
        show(sheet = inTokyo(isSaving = true))
        listOf(sameTime, row("Accra"), row("Tokyo")).forEach { it.assertIsNotEnabled().performClick() }
        country("Japan").assertIsNotEnabled().performClick()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun notSaved_saysSoAboveTheList_andCanBeTriedAgain() {
        show(sheet = inTokyo(problem = RealTimeProblem.NotSaved))
        text(R.string.real_time_not_saved).assertIsDisplayed()
        row("Accra").performClick()
        assertEquals(listOf("pick=Accra"), calls)
    }

    private fun assertNoList() {
        text(R.string.cities_search).assertDoesNotExist()
        sameTime.assertDoesNotExist()
    }

    @Test
    fun loading_noListYet() {
        show(sheet = RealTimeUiState())
        assertNoList()
    }

    @Test
    fun nameNotKnownYet_noTitle() {
        composeRule.setContent {
            TravelingTavernTheme { CitiesContent(RealTimeUiState(), CitiesUiState(), query = "", now = now, onBack = {}, onQueryChange = {}, onToggleCountry = {}, onPick = {}) }
        }
        composeRule.onNodeWithText("Where", substring = true).assertDoesNotExist()
    }

    @Test
    fun notRead_saysSo() {
        show(sheet = RealTimeUiState(problem = RealTimeProblem.LoadFailed))
        text(R.string.real_time_load_failed).assertIsDisplayed()
        assertNoList()
    }

    @Test
    fun newerVersion_saysSo() {
        show(sheet = RealTimeUiState(setting = RealTime(isNewer = true)))
        text(R.string.real_time_newer).assertIsDisplayed()
        assertNoList()
    }

    @Test
    fun largestFont_theLastCityCanBeReached() {
        show(sheet = inTokyo(problem = RealTimeProblem.NotSaved), fontScale = 2f)
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Japan"))
        country("Japan").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Tokyo") and isSelectable())
        row("Tokyo").assertIsDisplayed()
    }
}
