package com.tiffles.travelingtavern.ui.lorebooks

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.ui.lorebooks.components.ClearEntriesDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LorebookClearContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()

    private fun entry(uid: Int, isMemory: Boolean = false) = LorebookEntry(uid, "Entry $uid", emptyList(), "", true, isMemory)

    private fun openMenu(entries: List<LorebookEntry>) {
        composeRule.setContent {
            TravelingTavernTheme {
                LorebookDetailContent(
                    name = "Harbor City",
                    uiState = LorebookDetailUiState.Success("Harbor City", entries, false, emptyList(), emptyList(), false),
                    onBack = {}, onGlobalChange = {}, onEntryClick = {}, onAddEntry = {}, onPictureClick = {},
                    onDeleteClick = { calls += "delete" }, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {},
                    onClearClick = { calls += "clear" }
                )
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.lorebook_more_options)).performClick()
    }

    private fun showDialog(entries: List<LorebookEntry>, isWorking: Boolean = false) = composeRule.setContent {
        TravelingTavernTheme {
            ClearEntriesDialog("Harbor City", entries, isWorking, onConfirm = { calls += "confirm" }, onDismiss = { calls += "cancel" })
        }
    }

    private fun warning(count: Int) = context.resources.getQuantityString(R.plurals.lorebook_clear_warning, count, count, "Harbor City")

    private fun memories(count: Int) = context.resources.getQuantityString(R.plurals.lorebook_clear_memories, count, count)

    @Test
    fun theMenuOffersClear() {
        openMenu(listOf(entry(0)))

        composeRule.onNodeWithText(context.getString(R.string.lorebook_clear)).performClick()

        assertEquals(listOf("clear"), calls)
    }

    @Test
    fun aLorebookWithoutEntriesOffersOnlyDelete() {
        openMenu(emptyList())

        composeRule.onNodeWithText(context.getString(R.string.lorebook_clear)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.lorebook_delete)).assertIsDisplayed()
    }

    @Test
    fun theDialogSaysHowManyGoAndHowManyAreMemories() {
        showDialog(listOf(entry(0), entry(1, isMemory = true), entry(2, isMemory = true)))

        composeRule.onNodeWithText(warning(3)).assertIsDisplayed()
        composeRule.onNodeWithText(memories(2), substring = true).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.lorebook_clear_action)).performClick()

        assertEquals(listOf("confirm"), calls)
    }

    @Test
    fun withoutMemoriesTheDialogDoesNotMentionMemoryBooks() {
        showDialog(listOf(entry(0)))

        composeRule.onNodeWithText(warning(1)).assertIsDisplayed()
        composeRule.onNodeWithText("Memory Books", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.lorebook_cancel)).performClick()

        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun whileItClearsBothButtonsAreOff() {
        showDialog(listOf(entry(0)), isWorking = true)

        composeRule.onNodeWithText(context.getString(R.string.lorebook_clear_action)).assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.lorebook_cancel)).assertIsNotEnabled()
    }
}
