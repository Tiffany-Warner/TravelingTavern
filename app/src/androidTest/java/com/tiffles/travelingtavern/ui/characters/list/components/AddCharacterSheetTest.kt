package com.tiffles.travelingtavern.ui.characters.list.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportFailure
import com.tiffles.travelingtavern.ui.characters.list.AddCharacterEvents
import com.tiffles.travelingtavern.ui.characters.list.AddCharacterState
import com.tiffles.travelingtavern.ui.characters.list.AddCharacterStep
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddCharacterSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** What was tapped, in order. */
    private val taps = mutableListOf<String>()
    private var state by mutableStateOf(AddCharacterState())

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun show(step: AddCharacterStep, canImport: Boolean = true) {
        state = AddCharacterState(step, canImport)
        composeRule.setContent {
            TravelingTavernTheme {
                AddCharacterSheet(
                    state,
                    AddCharacterEvents(
                        onMakeNew = { taps += "new" },
                        onChooseFile = { taps += "file" },
                        onImportAnyway = { taps += "anyway" },
                        onCancelImport = { taps += "cancel" },
                        onDismiss = { taps += "dismiss" }
                    )
                )
            }
        }
    }

    private fun tap(id: Int) = composeRule.onNodeWithText(string(id)).performClick()

    @Test
    fun bothWaysToAddCanBeTapped() {
        show(AddCharacterStep.Choosing)

        tap(R.string.add_character_new)
        tap(R.string.add_character_import)

        assertEquals(listOf("new", "file"), taps)
    }

    @Test
    fun importWaitsForAReply() {
        show(AddCharacterStep.Choosing, canImport = false)

        composeRule.onNodeWithText(string(R.string.import_card_reply_running)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.add_character_import)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.add_character_new)).assertIsEnabled()
    }

    @Test
    fun importingCanBeCancelledWithTheButtonAndBack() {
        show(AddCharacterStep.Importing)

        composeRule.onNodeWithText(string(R.string.import_card_importing)).assertIsDisplayed()
        tap(R.string.import_card_cancel)
        Espresso.pressBack()
        composeRule.waitForIdle()

        assertEquals(listOf("cancel", "cancel"), taps)
    }

    @Test
    fun aCardThatReplacesExpressionPicturesSaysSo_andCanBeImportedOrNot() {
        show(AddCharacterStep.ReplacesExpressions("content://card", "Mira"))

        composeRule.onNodeWithText("You already have some for Mira", substring = true).assertIsDisplayed()
        tap(R.string.import_card_anyway)
        tap(R.string.import_card_cancel)

        assertEquals(listOf("anyway", "dismiss"), taps)
    }

    @Test
    fun aFileTheAppCannotLookIntoSaysSo_andCanBeImported() {
        show(AddCharacterStep.ReplacesExpressions("content://card", null))

        composeRule.onNodeWithText(string(R.string.import_card_may_replace_expressions)).assertIsDisplayed()
        tap(R.string.import_card_anyway)

        assertEquals(listOf("anyway"), taps)
    }

    @Test
    fun everyFailureHasItsTextAndTwoWaysOn() {
        val texts = mapOf(
            CardImportFailure.WrongType to R.string.import_card_wrong_type,
            CardImportFailure.TooBig to R.string.import_card_too_big,
            CardImportFailure.Unreadable to R.string.import_card_unreadable,
            CardImportFailure.ReplyRunning to R.string.import_card_reply_running,
            CardImportFailure.NoCharacter to R.string.import_card_no_character,
            CardImportFailure.NothingAdded to R.string.import_card_nothing_added,
            CardImportFailure.MaybeAdded to R.string.create_character_maybe_saved
        )
        show(AddCharacterStep.ImportFailed(CardImportFailure.WrongType))

        CardImportFailure.entries.forEach { failure ->
            state = AddCharacterState(AddCharacterStep.ImportFailed(failure))
            composeRule.onNodeWithText(string(texts.getValue(failure))).assertIsDisplayed()
        }
        tap(R.string.import_card_choose)
        tap(R.string.import_card_close)

        assertEquals(listOf("file", "dismiss"), taps)
    }
}
