package com.tiffles.travelingtavern.ui.chat.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.chat.ChatPickUiState
import com.tiffles.travelingtavern.ui.chat.PickOverlap
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChooseMessagesPartsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()

    private fun showBar(state: ChatPickUiState) = composeRule.setContent {
        TravelingTavernTheme { ChooseMessagesBar(state, onClear = { calls += "clear" }, onMakeMemory = { calls += "make" }) }
    }

    @Test
    fun nothingChosen_bothButtonsOff() {
        showBar(ChatPickUiState())
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_none)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_clear)).assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_make)).assertIsNotEnabled()
    }

    @Test
    fun oneChosen_asksForTheLast() {
        showBar(ChatPickUiState(first = 11))
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_one_picked, 11)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_now_last)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_make)).assertIsNotEnabled()
    }

    @Test
    fun aRange_makesAndClears() {
        showBar(ChatPickUiState(first = 11, last = 14, profile = "Main"))
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_profile, "Main")).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_make)).assertIsEnabled().performClick()
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_clear)).performClick()
        assertEquals(listOf("make", "clear"), calls)
    }

    @Test
    fun anOverlap_namesTheMemory_andMakeIsOff() {
        showBar(ChatPickUiState(first = 8, last = 12, overlap = PickOverlap(2)))
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_overlap, 2)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_make)).assertIsNotEnabled()
    }

    @Test
    fun anAllowedOverlap_warnsButMakes() {
        showBar(ChatPickUiState(first = 8, last = 12, overlap = PickOverlap(2), overlapAllowed = true))
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_overlap_allowed, 2)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_make)).assertIsEnabled()
    }

    @Test
    fun theTopBarsCloseStops() {
        composeRule.setContent { TravelingTavernTheme { ChooseMessagesTopBar(onClose = { calls += "close" }) } }
        composeRule.onNodeWithContentDescription(context.getString(R.string.choose_messages_close)).performClick()
        assertEquals(listOf("close"), calls)
    }

    @Test
    fun theHintSaysWhatToTap() {
        composeRule.setContent { TravelingTavernTheme { ChooseMessagesHint(ChatPickUiState()) } }
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_hint_first)).assertIsDisplayed()
    }
}
