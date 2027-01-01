package com.tiffles.travelingtavern.ui.memorybooks.memories.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.ui.components.EntryForm
import com.tiffles.travelingtavern.ui.components.KeywordEvents
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryEditorContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()

    private val editing = MemoryEditorUiState.Editing(
        form = EntryForm(title = "The keeper", keywords = listOf("lighthouse"), content = "Mara met the keeper."),
        title = MemoryTitle("[012] - ", "The keeper", "", 12),
        kind = MemoryKind.Memory,
        firstMessage = 120,
        lastMessage = 160
    )

    private fun show(state: MemoryEditorUiState) = composeRule.setContent {
        TravelingTavernTheme {
            MemoryEditorContent(
                uiState = state,
                actions = MemoryEditorActions(
                    onSave = { calls += "save" },
                    onDeleteClick = { calls += "delete?" },
                    onConfirmDelete = { calls += "delete" },
                    onCancelDelete = { calls += "cancel" },
                    onRetry = { calls += "retry" },
                    onDiscard = { calls += "discard" },
                    onKeepEditing = { calls += "keep" }
                ),
                keywordEvents = KeywordEvents(onType = { line, _ -> line }, onCommit = {}, onRemove = {}, onEdit = {})
            )
        }
    }

    @Test
    fun theNumberIsAFixedLabelBeforeTheTitle_andTheMessagesShow() {
        show(editing)

        composeRule.onNodeWithText("#12").assertIsDisplayed()
        composeRule.onNodeWithText("The keeper").assertIsDisplayed()
        composeRule.onNodeWithText("Messages 120–160").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memory_editor_enabled)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.entry_save)).performClick()
        assertEquals(listOf("save"), calls)
    }

    @Test
    fun theDeleteDialogSaysWhatMemoryBooksKeeps_andDeletesOrCancels() {
        show(editing.copy(confirmDelete = true))

        composeRule.onNodeWithText(context.getString(R.string.memory_editor_delete_message)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memory_editor_delete_warning)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memory_editor_delete)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.lorebook_cancel)).performClick()
        assertEquals(listOf("delete", "cancel"), calls)
    }

    @Test
    fun theTitleAndTheDeleteDialogNameTheKind_andASummarySaysThatItsMemoriesStayOff() {
        var state by mutableStateOf<MemoryEditorUiState>(MemoryEditorUiState.Loading)
        composeRule.setContent {
            TravelingTavernTheme {
                MemoryEditorContent(state, MemoryEditorActions(), KeywordEvents(onType = { line, _ -> line }, onCommit = {}, onRemove = {}, onEdit = {}))
            }
        }
        val texts = mapOf(
            MemoryKind.Memory to listOf(R.string.memory_editor_title, R.string.memory_editor_delete_title, R.string.memory_editor_delete_message),
            MemoryKind.Summary to listOf(R.string.memory_editor_title_summary, R.string.memory_editor_delete_title_summary, R.string.memory_editor_delete_message_summary),
            MemoryKind.Tracker to listOf(R.string.memory_editor_title_tracker, R.string.memory_editor_delete_title_tracker, R.string.memory_editor_delete_message_other),
            MemoryKind.Clip to listOf(R.string.memory_editor_title_clip, R.string.memory_editor_delete_title_clip, R.string.memory_editor_delete_message_other)
        )
        texts.forEach { (kind, shown) ->
            state = editing.copy(kind = kind, confirmDelete = true)
            shown.forEach { composeRule.onNodeWithText(context.getString(it)).assertExists() }
        }
    }

    @Test
    fun theMenuOffersDelete() {
        show(editing)
        composeRule.onNodeWithContentDescription(context.getString(R.string.lorebook_more_options)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.memory_editor_delete)).performClick()
        assertEquals(listOf("delete?"), calls)
    }

    @Test
    fun leavingWithChangesAsks_andBothAnswersCallBack() {
        show(editing.copy(showDiscard = true))
        composeRule.onNodeWithText(context.getString(R.string.discard_changes_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.discard_changes_keep_editing)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.discard_changes_discard)).performClick()
        assertEquals(listOf("keep", "discard"), calls)
    }

    @Test
    fun saveIsOffWhileSaving() {
        show(editing.copy(isWorking = true))
        composeRule.onNodeWithText(context.getString(R.string.entry_save)).assertIsNotEnabled()
    }

    @Test
    fun aFailedLoadOffersRetry() {
        show(MemoryEditorUiState.LoadFailed)
        composeRule.onNodeWithText(context.getString(R.string.lorebook_retry)).performClick()
        assertEquals(listOf("retry"), calls)
    }
}
