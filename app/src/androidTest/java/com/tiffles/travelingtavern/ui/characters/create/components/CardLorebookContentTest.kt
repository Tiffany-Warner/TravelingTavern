package com.tiffles.travelingtavern.ui.characters.create.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.characters.create.CardLorebookOffer
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CardLorebookContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val taps = mutableListOf<String>()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun show(offer: CardLorebookOffer) = composeRule.setContent {
        TravelingTavernTheme { CardLorebookContent(offer, "Juniper Hale", onAdd = { taps += "add" }, onNotNow = { taps += "not now" }) }
    }

    @Test
    fun oneEntry_andThatTheCharacterIsSaved() {
        show(CardLorebookOffer(entries = 1))
        composeRule.onNodeWithText("Juniper Hale is saved in your characters.").assertIsDisplayed()
        composeRule.onNodeWithText("It holds 1 entry about their world. Add it to your lorebooks and link it to Juniper Hale?").assertIsDisplayed()
    }

    @Test
    fun twelveEntries_andBothAnswers() {
        show(CardLorebookOffer(entries = 12))
        composeRule.onNodeWithText("It holds 12 entries about their world. Add it to your lorebooks and link it to Juniper Hale?").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.card_lorebook_failed)).assertDoesNotExist()

        composeRule.onNodeWithText(string(R.string.card_lorebook_add)).performClick()
        composeRule.onNodeWithText(string(R.string.card_lorebook_not_now)).performClick()

        assertEquals(listOf("add", "not now"), taps)
    }

    @Test
    fun whileAdding_bothButtonsAreOff() {
        show(CardLorebookOffer(entries = 12, isAdding = true))
        composeRule.onNode(hasContentDescription(string(R.string.card_lorebook_adding)) and hasClickAction()).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.card_lorebook_not_now)).assertIsNotEnabled()
    }

    @Test
    fun aFailureCanBeTriedAgain() {
        show(CardLorebookOffer(entries = 12, hasFailed = true))
        composeRule.onNodeWithText(string(R.string.card_lorebook_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.card_lorebook_add)).performClick()
        assertEquals(listOf("add"), taps)
    }
}
