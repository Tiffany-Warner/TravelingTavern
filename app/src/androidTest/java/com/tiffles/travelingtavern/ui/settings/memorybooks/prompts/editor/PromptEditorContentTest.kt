package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReloadWait
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PromptEditorContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private var saves = 0
    private var savesAnyway = 0
    private var copies = 0
    private var discards = 0
    private var overwrites = 0
    private var overwriteCancels = 0
    private var fullTaps = 0

    private fun show(state: PromptEditorUiState, reload: PromptReload = PromptReload.Idle) = composeRule.setContent {
        TravelingTavernTheme {
            PromptEditorContent(
                uiState = state,
                reload = reload,
                actions = PromptEditorActions(
                    onSave = { saves++ },
                    onSaveAnyway = { savesAnyway++ },
                    onMakeCopy = { copies++ },
                    onDiscard = { discards++ },
                    onOverwrite = { overwrites++ },
                    onCancelOverwrite = { overwriteCancels++ },
                    onOpenFullSillyTavern = { fullTaps++ }
                )
            )
        }
    }

    private val saveButton get() = composeRule.onNode(hasText(text(R.string.mb_prompt_save)).and(hasClickAction()))

    @Test
    fun aCustomPromptShowsItsNameTheHintTheUsersAndTheSaveNote_andSaveWaitsForAChange() {
        show(previewEditing())
        composeRule.onNodeWithText("Archivist").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompt_reply_hint)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompts_used_by_one, "Main")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompt_save_note)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompt_builtin)).assertDoesNotExist()
        saveButton.assertIsNotEnabled()
    }

    @Test
    fun aChangedPromptCanBeSaved() {
        show(previewEditing().let { it.copy(text = it.text + " More.") })
        saveButton.assertIsEnabled().performClick()
        assertEquals(1, saves)
    }

    @Test
    fun anEmptyPromptCanNotBeSaved_andSaysWhy() {
        show(previewEditing().copy(text = ""))
        saveButton.assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.mb_prompt_text_empty)).assertIsDisplayed()
    }

    @Test
    fun afterASaveTheNoteSaysSaved() {
        show(previewEditing().copy(saved = true))
        composeRule.onNodeWithText(text(R.string.mb_prompt_saved)).assertIsDisplayed()
    }

    @Test
    fun aBuiltinShowsItsNote_andMakeACopy() {
        show(previewEditing(builtin = true))
        composeRule.onNodeWithText(text(R.string.mb_prompt_builtin)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompt_make_copy)).performClick()
        assertEquals(1, copies)
    }

    @Test
    fun theJsonWarningAsksBeforeSaving() {
        show(previewEditing().copy(text = "Write a memory.", confirmJson = true))
        composeRule.onNodeWithText(text(R.string.mb_prompt_json_message)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompt_json_confirm)).performClick()
        assertEquals(1, savesAnyway)
    }

    @Test
    fun leavingWithChangesUsesTheDiscardDialog() {
        show(previewEditing().copy(text = "changed", showDiscard = true))
        composeRule.onNodeWithText(text(R.string.discard_changes_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.discard_changes_discard)).performClick()
        assertEquals(1, discards)
    }

    @Test
    fun anUncheckedVersionCanNotSave() {
        show(previewEditing(writable = false).let { it.copy(text = it.text + " More.") })
        composeRule.onNodeWithText(text(R.string.mb_prompts_unchecked)).assertIsDisplayed()
        saveButton.assertIsNotEnabled()
    }

    @Test
    fun unreadableOffersFullSillyTavern() {
        show(PromptEditorUiState.Unreadable)
        composeRule.onNodeWithText(text(R.string.mb_prompts_unreadable)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_open_full)).performClick()
        assertEquals(1, fullTaps)
    }

    @Test
    fun afterASaveTheLineSaysWhatTheReloadWaitsFor() {
        show(previewEditing().copy(saved = true), PromptReload.Waiting(PromptReloadWait.Reply))
        composeRule.onNodeWithText(text(R.string.mb_prompt_reload_reply)).assertIsDisplayed()
    }

    @Test
    fun beforeASaveTheLineSaysSavingReloads_evenWhileAnEarlierReloadWaits() {
        show(previewEditing(), PromptReload.Waiting(PromptReloadWait.Memory))
        composeRule.onNodeWithText(text(R.string.mb_prompt_save_note)).assertIsDisplayed()
    }

    @Test
    fun aPromptSavedElsewhereAsksFirst_SaveMineAndCancelReachTheirCallbacks() {
        show(previewEditing().copy(confirmOverwrite = true))
        composeRule.onNodeWithText(text(R.string.mb_prompt_changed_message)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompt_changed_confirm)).performClick()
        assertEquals(1, overwrites)
        composeRule.onNodeWithText(text(R.string.lorebook_cancel)).performClick()
        assertEquals(1, overwriteCancels)
    }
}
