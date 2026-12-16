package com.tiffles.travelingtavern.ui.lorebooks

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookTie
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.lorebooks.components.TieCharactersContent
import com.tiffles.travelingtavern.ui.lorebooks.components.TiedToSection
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LorebookTiesContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

    // No image URLs: the initial shows instead, and nothing touches the network.
    private fun character(name: String) = CharacterSummary("$name.png", name, "", "", null)

    private val mara = character("Mara")
    private val elias = character("Elias")
    private val rook = character("Rook")

    // ---- Tied to section ------------------------------------------------------------------

    private fun showSection(ties: List<LorebookTie>, personaNames: List<String> = emptyList(), onEdit: () -> Unit = {}) {
        composeRule.setContent {
            TravelingTavernTheme { TiedToSection(ties = ties, personaNames = personaNames, onEdit = onEdit) }
        }
    }

    @Test
    fun tiedCharactersShowWithTheirPrimaryOrAdditionalLabel() {
        showSection(listOf(LorebookTie(mara, isPrimary = true), LorebookTie(elias, isPrimary = false)))

        composeRule.onNodeWithText(string(R.string.lorebook_tied_to_count, 2)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Mara, ${string(R.string.lorebook_tie_primary)}").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Elias, ${string(R.string.lorebook_tie_additional)}").assertIsDisplayed()
    }

    @Test
    fun tieAndEditBothOpenTheSheet() {
        var opened = 0
        showSection(listOf(LorebookTie(elias, isPrimary = false)), onEdit = { opened++ })

        composeRule.onNodeWithContentDescription(string(R.string.lorebook_tie_description)).performClick()
        composeRule.onNodeWithText(string(R.string.lorebook_tied_edit)).performClick()

        assertEquals(2, opened)
    }

    @Test
    fun withNothingTiedOnlyTieShows() {
        showSection(emptyList())

        composeRule.onNodeWithText(string(R.string.lorebook_tied_to)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.lorebook_tie_description)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.lorebook_tied_edit)).assertDoesNotExist()
    }

    @Test
    fun personaLinksShowAsAReadOnlyLine() {
        showSection(emptyList(), personaNames = listOf("Quinn"))

        val line = context.resources.getQuantityString(R.plurals.lorebook_tied_personas, 1, "Quinn")
        composeRule.onNodeWithText(line).assertIsDisplayed()
    }

    @Test
    fun theCurrentPersonaAloneReadsAsYourCurrentPersona() {
        showSection(emptyList(), personaNames = listOf(""))

        composeRule.onNodeWithText(string(R.string.lorebook_tied_current_persona)).assertIsDisplayed()
    }

    // ---- Tie sheet -------------------------------------------------------------------------

    private val options = listOf(
        TieOption(mara, isTied = true, isPrimary = true),
        TieOption(elias, isTied = true, isPrimary = false),
        TieOption(rook, isTied = false, isPrimary = false)
    )

    private fun showSheet(options: List<TieOption>, onTieChange: (String, Boolean) -> Unit = { _, _ -> }, failed: Boolean = false) {
        composeRule.setContent {
            var query by remember { mutableStateOf("") }
            TravelingTavernTheme {
                TieCharactersContent(
                    options = options,
                    query = query,
                    onQueryChange = { query = it },
                    onTieChange = onTieChange,
                    failed = failed
                )
            }
        }
    }

    @Test
    fun tiedCharactersAreCheckedAndThePrimarySaysSo() {
        showSheet(options)

        composeRule.onNodeWithText("Mara").assertIsOn().assertIsEnabled()
        composeRule.onNodeWithText(string(R.string.lorebook_tie_primary)).assertIsDisplayed()
        composeRule.onNodeWithText("Elias").assertIsOn().assertIsEnabled()
        composeRule.onNodeWithText("Rook").assertIsOff().assertIsEnabled()
    }

    @Test
    fun tappingARowAsksForTheOtherState() {
        val changes = mutableListOf<Pair<String, Boolean>>()
        showSheet(options, onTieChange = { id, tied -> changes += id to tied })

        composeRule.onNodeWithText("Rook").performClick()
        composeRule.onNodeWithText("Elias").performClick()
        composeRule.onNodeWithText("Mara").performClick()

        assertEquals(listOf(rook.id to true, elias.id to false, mara.id to false), changes)
    }

    @Test
    fun aRowStillSavingCantBeTapped() {
        showSheet(listOf(TieOption(rook, isTied = true, isPrimary = false, isSaving = true)))

        composeRule.onNodeWithText("Rook").assertIsOn().assertIsNotEnabled()
    }

    @Test
    fun searchKeepsOnlyMatchingCharacters() {
        showSheet(options)

        composeRule.onNodeWithText(string(R.string.lorebook_tie_search)).performTextInput("ro")

        composeRule.onNodeWithText("Rook").assertIsDisplayed()
        composeRule.onNodeWithText("Mara").assertDoesNotExist()
        composeRule.onNodeWithText("Elias").assertDoesNotExist()
    }

    @Test
    fun aSearchWithNoMatchSaysSo() {
        showSheet(options)

        composeRule.onNodeWithText(string(R.string.lorebook_tie_search)).performTextInput("zz")

        composeRule.onNodeWithText(string(R.string.lorebook_tie_no_match)).assertIsDisplayed()
    }

    @Test
    fun aFailedChangeShowsInTheSheet() {
        showSheet(options, failed = true)

        composeRule.onNodeWithText(string(R.string.lorebook_tie_failed)).assertIsDisplayed()
    }

    // ---- Untie confirmation ----------------------------------------------------------------

    private fun showUntie(onConfirm: () -> Unit = {}, onDismiss: () -> Unit = {}) {
        composeRule.setContent {
            TravelingTavernTheme {
                ConfirmDialog(
                    title = context.getString(R.string.lorebook_untie_title, "Eldoria", "Elias"),
                    message = context.getString(R.string.lorebook_untie_message),
                    confirmLabel = context.getString(R.string.lorebook_untie_action),
                    onConfirm = onConfirm,
                    onDismiss = onDismiss
                )
            }
        }
    }

    @Test
    fun theUntieConfirmationNamesTheBookAndTheCharacter() {
        showUntie()

        composeRule.onNodeWithText("Untie Eldoria from Elias?").assertIsDisplayed()
        composeRule.onNodeWithText("The lorebook itself is kept.").assertIsDisplayed()
    }

    @Test
    fun aPrimaryUntieAddsTheExportLine() {
        composeRule.setContent {
            TravelingTavernTheme {
                ConfirmDialog(
                    title = context.getString(R.string.lorebook_untie_title, "Eldoria", "Mara"),
                    message = context.getString(R.string.lorebook_untie_message),
                    confirmLabel = context.getString(R.string.lorebook_untie_action),
                    onConfirm = {},
                    onDismiss = {},
                    note = context.getString(R.string.lorebook_untie_primary_note)
                )
            }
        }

        composeRule.onNodeWithText("An exported card will no longer include this lorebook.").assertIsDisplayed()
    }

    @Test
    fun untieConfirmsAndCancelDismisses() {
        var confirmed = false
        var dismissed = false
        showUntie(onConfirm = { confirmed = true }, onDismiss = { dismissed = true })

        composeRule.onNodeWithText(string(R.string.lorebook_untie_action)).performClick()
        composeRule.onNodeWithText(string(R.string.lorebook_cancel)).performClick()

        assertTrue(confirmed)
        assertTrue(dismissed)
    }

    // ---- Delete lorebook details ----------------------------------------------------------

    private fun showDeleteDetails(primaryCharacters: List<CharacterSummary>, personaNames: List<String> = emptyList()) {
        val state = LorebookDetailUiState.Success(
            name = "Eldoria",
            entries = emptyList(),
            isGlobal = false,
            primaryCharacters = primaryCharacters,
            personaNames = personaNames,
            isWorking = false,
            ties = primaryCharacters.map { LorebookTie(it, isPrimary = true) } + LorebookTie(elias, isPrimary = false)
        )
        composeRule.setContent {
            TravelingTavernTheme { Column { deleteDetails(state).forEach { Text(it) } } }
        }
    }

    private fun primaryLine(names: String, count: Int) =
        context.resources.getQuantityString(R.plurals.lorebook_delete_linked_primary, count, names)

    @Test
    fun deleteWithOnlyAdditionalTiesNamesNoLink() {
        showDeleteDetails(primaryCharacters = emptyList())

        composeRule.onAllNodesWithText("Elias", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Primary Lorebook", substring = true).assertCountEquals(0)
    }

    @Test
    fun deleteNamesOnlyThePrimaryCharacter() {
        showDeleteDetails(primaryCharacters = listOf(mara))

        composeRule.onNodeWithText(primaryLine("Mara", 1)).assertIsDisplayed()
        composeRule.onAllNodesWithText("Elias", substring = true).assertCountEquals(0)
    }

    @Test
    fun deleteNamesAPersonaInItsOwnLine() {
        showDeleteDetails(primaryCharacters = emptyList(), personaNames = listOf("Rook"))

        composeRule.onNodeWithText(string(R.string.lorebook_delete_linked, "Rook")).assertIsDisplayed()
    }
}
