package com.tiffles.travelingtavern.ui.settings.presets

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.presets.PresetNameError
import com.tiffles.travelingtavern.domain.model.presets.RulesState
import com.tiffles.travelingtavern.ui.settings.presets.components.ImportEvents
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PresetsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val content = PresetsUiState.Content(listOf("Default", "Evening", "Snappy"), selected = "Default")

    private fun text(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private fun plural(id: Int, count: Int) =
        InstrumentationRegistry.getInstrumentation().targetContext.resources.getQuantityString(id, count, count)
    private fun node(id: Int, vararg args: Any) = composeRule.onNodeWithText(text(id, *args))
    private fun menuOf(name: String) = composeRule.onNodeWithContentDescription(text(R.string.presets_more_options, name))

    private fun show(state: PresetsUiState) = composeRule.setContent {
        TravelingTavernTheme {
            PresetsContent(
                state,
                PresetsActions(
                    onBack = { calls += "back" }, onRetry = { calls += "retry" }, onOpenFullSillyTavern = { calls += "full" },
                    onUse = { calls += "use $it" }, onSaveCopy = { calls += "copy" }, onDropChanges = { calls += "drop" },
                    onRename = { calls += "rename $it" }, onNameChange = { calls += "name $it" }, onSaveName = { calls += "save" },
                    onDismissRename = { calls += "cancel" }, onOpenRules = { calls += "rules $it" }
                )
            )
        }
    }

    @Test
    fun list_marksTheOneInUse_andATapUsesAnother() {
        show(content)
        node(R.string.presets_intro).assertIsDisplayed()
        composeRule.onNodeWithText("Default").assertIsSelected()
        composeRule.onNodeWithText("Evening").assertIsNotSelected().performClick()
        composeRule.onNodeWithContentDescription(text(R.string.chat_back)).performClick()
        assertEquals(listOf("use Evening", "back"), calls)
        composeRule.onAllNodesWithText(text(R.string.presets_generating)).assertCountEquals(0)
    }

    @Test
    fun oneEntry_isANormalList_withRenameInItsMenu() {
        show(content.copy(names = listOf("Default")))
        menuOf("Default").performClick()
        node(R.string.text_rules_title).assertDoesNotExist()
        node(R.string.presets_rename).performClick()
        assertEquals(listOf("rename Default"), calls)
    }

    @Test
    fun aPresetWithRules_saysHowManyAndWhetherTheyAreOn_andOpensThem() {
        show(content.copy(rules = mapOf("Evening" to RulesState(4, on = false), "Snappy" to RulesState(1, on = true))))
        composeRule.onNodeWithText(plural(R.plurals.presets_rules_off, 4)).assertIsDisplayed()
        composeRule.onNodeWithText(plural(R.plurals.presets_rules_on, 1)).assertIsDisplayed()
        menuOf("Evening").performClick()
        node(R.string.text_rules_title).performClick()
        assertEquals(listOf("rules Evening"), calls)
    }

    @Test
    fun import_choosesAFile_andWaitsWhileItOpens() {
        var state by mutableStateOf(content)
        composeRule.setContent {
            TravelingTavernTheme { PresetsContent(state, PresetsActions(import = ImportEvents(onChooseFile = { calls += "file" }))) }
        }
        node(R.string.presets_import).assertIsEnabled().performClick()
        assertEquals(listOf("file"), calls)
        state = content.copy(importing = ImportStep.Opening)
        composeRule.onNodeWithContentDescription(text(R.string.presets_import_opening), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Evening").assertIsNotEnabled()
    }

    @Test
    fun theRulesPage_isInPlaceOfTheList_andBackGoesToIt() {
        show(content.copy(rulesPage = TextRulesUiState.LoadFailed))
        node(R.string.text_rules_failed).assertIsDisplayed()
        composeRule.onNodeWithText("Evening").assertDoesNotExist()
    }

    @Test
    fun switching_showsASpinnerInItsRow_andTurnsEverythingOff() {
        show(content.copy(switchingTo = "Evening"))
        composeRule.onNodeWithContentDescription(text(R.string.presets_switching), useUnmergedTree = true).assertIsDisplayed()
        content.names.filter { it != "Evening" }.forEach { composeRule.onNodeWithText(it).assertIsNotEnabled() }
        content.names.forEach { menuOf(it).assertIsNotEnabled() }
        node(R.string.presets_import).assertIsNotEnabled()
    }

    @Test
    fun generating_saysToWait_andTurnsEverythingOff() {
        show(content.copy(generating = true))
        node(R.string.presets_generating).assertIsDisplayed()
        content.names.forEach {
            composeRule.onNodeWithText(it).assertIsNotEnabled()
            menuOf(it).assertIsNotEnabled()
        }
        node(R.string.presets_import).assertIsNotEnabled()
    }

    @Test
    fun otherApi_hasNoList_andOpensFullSillyTavern() {
        show(PresetsUiState.OtherApi("Text Completion"))
        node(R.string.presets_other_api, "Text Completion").assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.presets_intro)).assertCountEquals(0)
        node(R.string.webview_open_full).performClick()
        assertEquals(listOf("full"), calls)
    }

    @Test
    fun error_showsTheBannerWithRetry() {
        show(PresetsUiState.Error(PageError.Unreachable))
        node(R.string.webview_retry).performClick()
        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun unsavedSheet_namesBoth_andOffersBothWays() {
        show(content.copy(unsaved = UnsavedSheet("Evening")))
        node(R.string.presets_unsaved_title, "Default").assertIsDisplayed()
        node(R.string.presets_unsaved_text, "Evening").assertIsDisplayed()
        node(R.string.presets_save_copy).performClick()
        node(R.string.presets_drop_changes).performClick()
        assertEquals(listOf("copy", "drop"), calls)
    }

    @Test
    fun unsavedSheet_withoutAPresetInUse_andAFailedCopy() {
        show(content.copy(selected = null, unsaved = UnsavedSheet("Evening", copyFailed = true)))
        node(R.string.presets_unsaved_title_none).assertIsDisplayed()
        node(R.string.presets_unsaved_text_none, "Evening").assertIsDisplayed()
        node(R.string.presets_copy_failed).assertIsDisplayed()
        node(R.string.presets_save_copy).assertIsEnabled()
    }

    @Test
    fun unsavedSheet_isOffWhileTheCopyIsSaved() {
        show(content.copy(switchingTo = "Evening", unsaved = UnsavedSheet("Evening", isSavingCopy = true)))
        composeRule.onNodeWithContentDescription(text(R.string.presets_saving), useUnmergedTree = true).assertIsDisplayed()
        node(R.string.presets_drop_changes).assertIsNotEnabled()
    }

    @Test
    fun aReplyThatStarts_saysToWait_inTheSheetToo() {
        show(content.copy(generating = true, unsaved = UnsavedSheet("Evening")))
        // One behind the sheet, one in it.
        composeRule.onAllNodesWithText(text(R.string.presets_generating)).assertCountEquals(2)
        node(R.string.presets_save_copy).assertIsNotEnabled()
    }

    @Test
    fun aReplyThatStarts_saysToWait_inTheRenameDialogToo() {
        show(content.copy(generating = true, renaming = RenameDialog("Evening", "Night")))
        composeRule.onAllNodesWithText(text(R.string.presets_generating)).assertCountEquals(2)
        node(R.string.presets_save).assertIsNotEnabled()
    }

    @Test
    fun infoIcon_opensTheSheet() {
        show(content)
        composeRule.onNodeWithContentDescription(text(R.string.presets_info_title)).performClick()
        node(R.string.presets_info_what).assertIsDisplayed()
        node(R.string.presets_info_files).assertIsDisplayed()
    }

    @Test
    fun rename_savesOnlyAUsableNewName() {
        var state by mutableStateOf(content.copy(renaming = RenameDialog("Evening", "Night")))
        composeRule.setContent {
            TravelingTavernTheme {
                PresetsContent(
                    state,
                    PresetsActions(
                        // The field keeps what is typed, as it does in the app.
                        onNameChange = { calls += "name $it"; state = content.copy(renaming = RenameDialog("Evening", it)) },
                        onSaveName = { calls += "save" }, onDismissRename = { calls += "cancel" }
                    )
                )
            }
        }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Nights")
        node(R.string.presets_save).assertIsEnabled().performClick()
        node(R.string.name_dialog_cancel).performClick()
        assertEquals(listOf("name Nights", "save", "cancel"), calls)
    }

    @Test
    fun rename_unchanged_canNotBeSaved() {
        show(content.copy(renaming = RenameDialog("Evening")))
        node(R.string.presets_save).assertIsNotEnabled()
    }

    @Test
    fun rename_empty_saysSo() = showsNameError("", R.string.preset_name_empty)

    @Test
    fun rename_taken_saysSo() = showsNameError("snappy", R.string.preset_name_taken)

    @Test
    fun rename_onlyCapitals_saysSo() = showsNameError("EVENING", R.string.preset_name_same)

    private fun showsNameError(name: String, message: Int) {
        show(content.copy(renaming = RenameDialog("Evening", name)))
        node(message).assertIsDisplayed()
        node(R.string.presets_save).assertIsNotEnabled()
    }

    @Test
    fun rename_refusedBySillyTavern_saysWhy() {
        show(content.copy(renaming = RenameDialog("Evening", "Night", refusal = PresetNameError.Taken)))
        node(R.string.preset_name_taken).assertIsDisplayed()
    }

    @Test
    fun rename_saving_locksTheDialog() {
        show(content.copy(renaming = RenameDialog("Evening", "Night", isSaving = true)))
        composeRule.onNodeWithContentDescription(text(R.string.presets_saving), useUnmergedTree = true).assertIsDisplayed()
        node(R.string.name_dialog_cancel).assertIsNotEnabled()
    }

    @Test
    fun rename_failed_saysSoAndCanTryAgain() {
        show(content.copy(renaming = RenameDialog("Evening", "Night", failed = true)))
        node(R.string.presets_rename_failed).assertIsDisplayed()
        node(R.string.presets_save).assertIsEnabled()
    }
}
