package com.tiffles.travelingtavern.ui.chat.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.ui.chat.ChatDisplayUiState
import com.tiffles.travelingtavern.ui.chat.DisplaySwitch
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatDisplayContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<Pair<DisplaySwitch, Boolean>>()
    private val display = MemoryBooksDisplay(line = true, jumpButton = false, clipButton = true)

    private fun show(state: ChatDisplayUiState) = composeRule.setContent {
        TravelingTavernTheme { ChatDisplayContent(state = state, onSet = { switch, on -> calls += switch to on }) }
    }

    @Test
    fun showsTheSwitches_andSaysItsSavedInSillyTavern() {
        show(ChatDisplayUiState(open = true, display = display))

        composeRule.onNodeWithText(context.getString(R.string.chat_display_saved_in_sillytavern)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.chat_display_line)).assertIsOn()
        composeRule.onNodeWithText(context.getString(R.string.chat_display_jump)).assertIsOff()
        composeRule.onNodeWithText(context.getString(R.string.chat_display_clip)).assertIsOn()
    }

    @Test
    fun aTapTogglesItsSwitch() {
        show(ChatDisplayUiState(open = true, display = display))
        composeRule.onNodeWithText(context.getString(R.string.chat_display_jump)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.chat_display_line)).performClick()
        assertEquals(listOf(DisplaySwitch.JumpButton to true, DisplaySwitch.Line to false), calls)
    }

    @Test
    fun duringAReply_theChangedSwitchSaysWhenItShows() {
        show(ChatDisplayUiState(open = true, display = display, waiting = DisplaySwitch.Line))
        composeRule.onNodeWithText(context.getString(R.string.chat_display_after_reply)).assertIsDisplayed()
    }

    @Test
    fun clipTurnedOn_saysItShowsAfterAReload() {
        show(ChatDisplayUiState(open = true, display = display, clipTurnedOn = true))
        composeRule.onNodeWithText(context.getString(R.string.chat_display_clip_after_reload)).assertIsDisplayed()
    }

    @Test
    fun settingsThatCantBeRead() {
        show(ChatDisplayUiState(open = true, loadFailed = true))
        composeRule.onNodeWithText(context.getString(R.string.chat_display_load_failed)).assertIsDisplayed()
    }
}
