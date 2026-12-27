package com.tiffles.travelingtavern.ui.chat.realtime.components

import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.ui.chat.ChatActions
import com.tiffles.travelingtavern.ui.chat.ChatContent
import com.tiffles.travelingtavern.ui.chat.ChatUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class ClockLineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val losAngeles = ZoneId.of("America/Los_Angeles")
    private val tokyo = City("Asia/Tokyo", "Tokyo", "Japan")
    private var taps = 0

    private fun show(city: City = tokyo, enabled: Boolean = true, fontScale: Float = 1f) = composeRule.setContent {
        val english = Configuration(LocalConfiguration.current).apply { setLocale(Locale.US) }
        TravelingTavernTheme {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalConfiguration provides english) {
                ClockLineContent(city, ZonedDateTime.of(2026, 12, 24, 8, 12, 0, 0, losAngeles), "Haru", enabled) { taps++ }
            }
        }
    }

    /** The line is found by what TalkBack reads; Android may put a narrow space before AM. */
    private fun line(city: String) = composeRule.onNodeWithContentDescription("$city for Haru. Real time", substring = true)

    @Test
    fun anotherTime_showsAndCanBeTapped() {
        show()
        line("Tokyo").assertIsDisplayed().assertHasClickAction().performClick()
        assertEquals(1, taps)
        val clock = if (DateFormat.is24HourFormat(context)) "01:12" else "1:12"
        composeRule.onNodeWithText(clock, substring = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("It's $clock", substring = true).assertIsDisplayed()
    }

    @Test
    fun theSameHour_showsNothing() {
        show(City("America/Tijuana", "Tijuana", "Mexico"))
        line("Tijuana").assertDoesNotExist()
    }

    @Test
    fun whileAReplyIsWritten_itShowsButCannotBeTapped() {
        show(enabled = false)
        line("Tokyo").assertIsDisplayed().assertIsNotEnabled().performClick()
        assertEquals(0, taps)
    }

    @Test
    fun fontOnePointThree_stillShows() {
        show(fontScale = 1.3f)
        line("Tokyo").assertIsDisplayed()
    }

    @Test
    fun aLargerFont_showsNothing() {
        show(fontScale = 1.31f)
        line("Tokyo").assertDoesNotExist()
    }

    @Test
    fun aLongName_keepsTheMenuAndTheLine() {
        val name = "Maximiliana Theodora Featherstonehaugh-Cholmondeley the Third"
        val haru = CharacterSummary("Haru.png", name, avatarUrl = "", portraitUrl = "", lastChatAt = null)
        // A city that is never at the phone's own time.
        val city = if (ZoneId.systemDefault() == ZoneId.of("Asia/Tokyo")) City("Africa/Accra", "Accra", "Ghana") else tokyo
        composeRule.setContent {
            TravelingTavernTheme {
                ChatContent(ChatUiState.Ready(haru), input = "", actions = ChatActions(onOpenRealTime = { taps++ }), clockCity = city)
            }
        }
        composeRule.onNodeWithText(name).assertIsDisplayed()
        val menu = composeRule.onNodeWithContentDescription(context.getString(R.string.chat_more))
        menu.assertIsDisplayed()
        assertTrue(menu.getUnclippedBoundsInRoot().right <= composeRule.onRoot().getUnclippedBoundsInRoot().right + 1.dp)
        composeRule.onNodeWithContentDescription("${city.name} for $name", substring = true).performClick()
        assertEquals(1, taps)
    }

    @Test
    fun noCity_onlyTheName() {
        val haru = CharacterSummary("Haru.png", "Haru", avatarUrl = "", portraitUrl = "", lastChatAt = null)
        composeRule.setContent { TravelingTavernTheme { ChatContent(ChatUiState.Ready(haru), input = "", actions = ChatActions()) } }
        composeRule.onNodeWithText("Haru").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Real time", substring = true).assertDoesNotExist()
    }
}
