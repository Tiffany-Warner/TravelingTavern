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
import com.tiffles.travelingtavern.ui.components.EntryForm
import com.tiffles.travelingtavern.ui.components.KeywordEvents
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LorebookEntryContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()
    private val wood = EntryForm(title = "Wood", keywords = listOf("wood"), content = "Trees")

    private fun show(state: LorebookEntryUiState) {
        composeRule.setContent {
            TravelingTavernTheme {
                LorebookEntryContent(
                    uiState = state,
                    onBack = { calls += "back" },
                    onFormChange = { calls += "change" },
                    keywordEvents = KeywordEvents(onType = { line, _ -> line }, onCommit = {}, onRemove = {}, onEdit = {}),
                    onSave = { calls += "save" },
                    onDeleteClick = { calls += "delete" },
                    onRetry = { calls += "retry" },
                    onDiscard = { calls += "discard" },
                    onKeepEditing = { calls += "keep" }
                )
            }
        }
    }

    @Test
    fun discardDialogShowsAndCallsBack() {
        show(LorebookEntryUiState.Editing(wood.copy(content = "Tall trees"), isNew = false, original = wood, showDiscard = true))

        composeRule.onNodeWithText(context.getString(R.string.discard_changes_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.discard_changes_keep_editing)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.discard_changes_discard)).performClick()

        assertEquals(listOf("keep", "discard"), calls)
    }

    @Test
    fun aNewEntryAsksToDiscardTheEntry() {
        show(LorebookEntryUiState.Editing(EntryForm(title = "Glade"), isNew = true, original = EntryForm(), showDiscard = true))

        composeRule.onNodeWithText(context.getString(R.string.entry_discard_new_title)).assertIsDisplayed()
    }

    @Test
    fun noDialogWithoutTheQuestion() {
        show(LorebookEntryUiState.Editing(wood, isNew = false))

        composeRule.onNodeWithText(context.getString(R.string.discard_changes_title)).assertDoesNotExist()
    }

    @Test
    fun saveAndDeleteFromTheMenuCallBack() {
        show(LorebookEntryUiState.Editing(wood, isNew = false))

        composeRule.onNodeWithText(context.getString(R.string.entry_save)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.lorebook_more_options)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.entry_delete)).performClick()

        assertEquals(listOf("save", "delete"), calls)
    }

    @Test
    fun aNewEntryHasNoDeleteMenu_andSaveWaitsWhileSaving() {
        show(LorebookEntryUiState.Editing(wood, isNew = true, isWorking = true))

        composeRule.onNodeWithContentDescription(context.getString(R.string.lorebook_more_options)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.entry_save)).assertIsNotEnabled()
    }

    @Test
    fun aFailedLoadOffersRetry_withoutSave() {
        show(LorebookEntryUiState.LoadFailed)

        composeRule.onNodeWithText(context.getString(R.string.entry_load_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.entry_save)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.lorebook_retry)).performClick()

        assertEquals(listOf("retry"), calls)
    }
}
