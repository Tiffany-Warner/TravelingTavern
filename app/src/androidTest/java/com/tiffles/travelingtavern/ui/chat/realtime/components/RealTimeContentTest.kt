package com.tiffles.travelingtavern.ui.chat.realtime.components

import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.model.characters.RealTime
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
class RealTimeContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = ZonedDateTime.of(2026, 12, 25, 1, 12, 0, 0, ZoneId.of("UTC"))
    private val calls = mutableListOf<String>()

    private fun show(state: RealTimeUiState, fontScale: Float = 1f) = composeRule.setContent {
        val english = Configuration(LocalConfiguration.current).apply { setLocale(Locale.US) }
        TravelingTavernTheme {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalConfiguration provides english
            ) {
                RealTimeContent(
                    state = state.copy(isOpen = true, characterName = "Haru"),
                    now = now,
                    onSetOn = { calls += "on=$it" },
                    onSetNoticesAway = { calls += "away=$it" },
                    onChooseHome = { calls += "home" },
                    onEditPrompts = { calls += "prompts" },
                    onInfo = { calls += "$it" }
                )
            }
        }
    }

    /** [expected] as one of the node's texts; Android may put a narrow space before AM. */
    private fun showsText(expected: String) = SemanticsMatcher("shows '$expected'") { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.replace('\u202F', ' ') == expected }
    }

    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(context.getString(id, *args))
    private val on get() = text(R.string.real_time_on)
    private val away get() = text(R.string.real_time_away)
    private val card get() = text(R.string.real_time_now, "Haru")

    /** On the switch itself: the info icon can sit in the middle of the row. */
    private fun SemanticsNodeInteraction.tapSwitch() = performTouchInput { click(centerRight - Offset(20f, 0f)) }

    @Test
    fun loading_showsOnlyTheTitle() {
        show(RealTimeUiState())
        text(R.string.real_time_title).assertIsDisplayed()
        on.assertDoesNotExist()
        text(R.string.real_time_load_failed).assertDoesNotExist()
    }

    @Test
    fun off_onlyTheFirstSwitch_andATapTurnsItOn() {
        show(RealTimeUiState(setting = RealTime()))
        text(R.string.real_time_on_detail, "Haru").assertIsDisplayed()
        card.assertDoesNotExist()
        away.assertDoesNotExist()
        on.assertIsOff().tapSwitch()
        assertEquals(listOf("on=true"), calls)
    }

    @Test
    fun on_showsTheTimeAndTheSecondSwitch() {
        show(RealTimeUiState(setting = RealTime(isOn = true)))
        card.assertIsDisplayed()
        val clock = if (DateFormat.is24HourFormat(context)) "01:12" else "1:12 AM"
        listOf(clock, "Friday, December 25").forEach { composeRule.onNode(showsText(it)).assertIsDisplayed() }
        away.assertIsOn().tapSwitch()
        on.assertIsOn().tapSwitch()
        assertEquals(listOf("away=false", "on=false"), calls)
    }

    @Test
    fun home_sameTimeAsYou_andATapOpensTheList() {
        show(RealTimeUiState(setting = RealTime(isOn = true)))
        text(R.string.real_time_same_time).assertIsDisplayed()
        text(R.string.real_time_home).performClick()
        assertEquals(listOf("home"), calls)
    }

    @Test
    fun home_aCity_withItsTimeInTheCard() {
        show(RealTimeUiState(setting = RealTime(isOn = true), home = City("Asia/Tokyo", "Osaka", "Japan")))
        composeRule.onNodeWithText("Osaka, Japan").assertIsDisplayed()
        text(R.string.real_time_same_time).assertDoesNotExist()
        composeRule.onNode(showsText(if (DateFormat.is24HourFormat(context)) "10:12" else "10:12 AM")).assertIsDisplayed()
    }

    @Test
    fun home_aCountryOfTheSameNameIsSaidOnce() {
        show(RealTimeUiState(setting = RealTime(isOn = true), home = City("Asia/Singapore", "Singapore", "Singapore")))
        composeRule.onNodeWithText("Singapore").assertIsDisplayed()
    }

    @Test
    fun noticesAwayOff_showsOff() {
        show(RealTimeUiState(setting = RealTime(isOn = true, noticesAway = false)))
        away.assertIsOff()
    }

    @Test
    fun saving_bothSwitchesAreDisabled() {
        show(RealTimeUiState(setting = RealTime(isOn = true), isSaving = true))
        on.assertIsOn().assertIsNotEnabled().tapSwitch()
        away.assertIsNotEnabled().tapSwitch()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun notSaved_saysSo_andCanBeTriedAgain() {
        show(RealTimeUiState(setting = RealTime(), problem = RealTimeProblem.NotSaved))
        text(R.string.real_time_not_saved).assertIsDisplayed()
        on.assertIsOff().assertIsEnabled()
    }

    @Test
    fun busy_saysToWaitForTheReply() {
        show(RealTimeUiState(setting = RealTime(), problem = RealTimeProblem.Busy))
        text(R.string.real_time_busy).assertIsDisplayed()
        text(R.string.real_time_not_saved).assertDoesNotExist()
    }

    @Test
    fun couldntRead_saysSo_withoutSwitches() {
        show(RealTimeUiState(problem = RealTimeProblem.LoadFailed))
        text(R.string.real_time_load_failed).assertIsDisplayed()
        on.assertDoesNotExist()
    }

    @Test
    fun newerVersion_saysSo_withoutSwitches() {
        show(RealTimeUiState(setting = RealTime(isNewer = true)))
        text(R.string.real_time_newer).assertIsDisplayed()
        on.assertDoesNotExist()
    }

    @Test
    fun infoIcons_areTheirOwnTapTargets() {
        show(RealTimeUiState(setting = RealTime(isOn = true)))
        composeRule.onNodeWithContentDescription(context.getString(R.string.real_time_on_info_label)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.real_time_away_info_label)).performClick()
        assertEquals(listOf("KnowsTheTime", "NoticesAway"), calls)
    }

    @Test
    fun largestFont_everythingCanBeReached() {
        show(RealTimeUiState(setting = RealTime(isOn = true), problem = RealTimeProblem.NotSaved), fontScale = 2f)
        on.assertIsDisplayed()
        card.performScrollTo().assertIsDisplayed()
        away.performScrollTo().tapSwitch()
        assertEquals(listOf("away=false"), calls)
    }

    @Test
    fun editPrompts_showsOnlyWhileItIsOn_alsoWithoutNoticesAway() {
        var isOn by mutableStateOf(true)
        composeRule.setContent {
            TravelingTavernTheme {
                RealTimeContent(
                    state = RealTimeUiState(isOpen = true, characterName = "Haru", setting = RealTime(isOn = isOn, noticesAway = false)),
                    now = now, onSetOn = {}, onSetNoticesAway = {}, onChooseHome = {}, onEditPrompts = { calls += "prompts" }, onInfo = {}
                )
            }
        }
        text(R.string.app_prompts_edit).performScrollTo().performClick()
        assertEquals(listOf("prompts"), calls)
        isOn = false
        text(R.string.app_prompts_edit).assertDoesNotExist()
    }
}
