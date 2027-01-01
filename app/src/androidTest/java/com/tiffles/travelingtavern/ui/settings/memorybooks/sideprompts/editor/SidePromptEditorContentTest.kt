package com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
class SidePromptEditorContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private var saves = 0
    private var overwrites = 0
    private var discards = 0
    private var fullTaps = 0
    private var backs = 0

    private fun show(state: SidePromptEditorUiState, reload: PromptReload = PromptReload.Idle) = composeRule.setContent {
        TravelingTavernTheme {
            SidePromptEditorContent(
                uiState = state,
                reload = reload,
                actions = SidePromptEditorActions(
                    onBack = { backs++ },
                    onSave = { saves++ },
                    onOverwrite = { overwrites++ },
                    onDiscard = { discards++ },
                    onOpenFullSillyTavern = { fullTaps++ }
                )
            )
        }
    }

    @Test
    fun showsTheThreeFields_whenItRuns_andWhereTheRestIsSetUp_andSaveWaitsForAChange() {
        show(previewSideEditing())

        composeRule.onNodeWithText(text(R.string.mb_side_edit_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_side_runs_after_memory)).assertIsDisplayed()
        composeRule.onNodeWithText("Plotpoints").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_side_elsewhere)).assertIsDisplayed()
        composeRule.onNodeWithText("Analyze the scene for plot threads.").assertIsDisplayed()
        composeRule.onNodeWithText("=== Plot Points ===").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompt_save_note)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompt_save)).assertIsNotEnabled()
    }

    @Test
    fun saveCallsBackWhenSomethingChanged() {
        show(previewSideEditing().copy(format = "Changed"))
        composeRule.onNodeWithText(text(R.string.mb_prompt_save)).assertIsEnabled().performClick()
        assertEquals(1, saves)
    }

    @Test
    fun anEmptyPromptSaysMemoryBooksNeedsOne_andSaveIsOff() {
        show(previewSideEditing().copy(text = ""))
        composeRule.onNodeWithText(text(R.string.mb_prompt_text_empty)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompt_save)).assertIsNotEnabled()
    }

    @Test
    fun aMacroRefusalNamesTheMacro_andOpensFullSillyTavern() {
        show(previewSideEditing().copy(text = "About {{topic}}", refusal = SideMacroRefusal(SideMacroRefusal.Kind.Macro, listOf("{{topic}}", "{{place}}"))))
        composeRule.onNodeWithText(text(R.string.mb_side_macro, "{{topic}}, {{place}}")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_open_full)).performClick()
        assertEquals(1, fullTaps)
    }

    @Test
    fun aKeywordRefusalNamesTheMacro() {
        show(previewSideEditing().copy(text = "No macro", refusal = SideMacroRefusal(SideMacroRefusal.Kind.KeywordMacro, listOf("{{topic}}"))))
        composeRule.onNodeWithText(text(R.string.mb_side_keyword_macro, "{{topic}}")).assertIsDisplayed()
    }

    @Test
    fun changedInSillyTavernAsksBeforeSavingOver() {
        show(previewSideEditing().copy(format = "Mine", confirmOverwrite = true))
        composeRule.onNodeWithText(text(R.string.mb_prompt_changed_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompt_changed_confirm)).performClick()
        assertEquals(1, overwrites)
    }

    @Test
    fun theDiscardDialogDiscards() {
        show(previewSideEditing().copy(format = "Mine", showDiscard = true))
        composeRule.onNodeWithText(text(R.string.discard_changes_title)).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.discard_changes_discard)) and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, discards)
    }

    @Test
    fun anUncheckedVersionSaysSo_andSaveIsOff() {
        show(previewSideEditing(writable = false).copy(format = "Changed"))
        composeRule.onNodeWithText(text(R.string.mb_side_unchecked)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompt_save)).assertIsNotEnabled()
    }

    @Test
    fun afterASaveTheLineFollowsTheReload() {
        show(previewSideEditing().copy(saved = true), reload = PromptReload.Waiting(PromptReloadWait.Memory))
        composeRule.onNodeWithText(text(R.string.mb_prompt_reload_memory)).assertIsDisplayed()
    }

    @Test
    fun unreadableOffersFullSillyTavern() {
        show(SidePromptEditorUiState.Unreadable)
        composeRule.onNodeWithText(text(R.string.mb_side_unreadable)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_open_full)).performClick()
        assertEquals(1, fullTaps)
    }

    @Test
    fun aPromptThatIsGoneSaysSo_andGoesBack() {
        show(SidePromptEditorUiState.Gone)
        composeRule.onNodeWithText(text(R.string.mb_side_gone)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.chat_back)).performClick()
        assertEquals(1, backs)
    }
}
