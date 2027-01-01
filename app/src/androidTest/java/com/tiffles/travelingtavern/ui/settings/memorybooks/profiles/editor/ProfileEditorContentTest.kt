package com.tiffles.travelingtavern.ui.settings.memorybooks.profiles.editor

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.ui.settings.memorybooks.previewSetup
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileEditorContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private val setup = previewSetup()
    private val prompts = listOf(MemoryPrompt("summary", "Summary"), MemoryPrompt("comprehensive", "Comprehensive"))
    private val pickers = mutableListOf<ProfileEditorPicker>()
    private var saves = 0
    private var deletes = 0
    private var full = 0

    private fun show(state: ProfileEditorUiState) = composeRule.setContent {
        TravelingTavernTheme {
            ProfileEditorContent(
                uiState = state,
                actions = ProfileEditorActions(
                    onOpenPicker = { pickers += it },
                    onSave = { saves++ },
                    onDelete = { deletes++ },
                    onOpenFullSillyTavern = { full++ }
                )
            )
        }
    }

    private fun editing(mode: ProfileEditorMode, index: Int) = editingState(mode, setup.profiles[index], setup, prompts)

    private fun editableIndex() = setup.profiles.indexOfFirst { !it.builtin && it.lock == null }

    @Test
    fun anEditableProfile_showsItsFields_andSaveWaitsForAChange() {
        val state = editing(ProfileEditorMode.Edit, editableIndex())
        show(state)
        composeRule.onNode(hasSetTextAction() and hasText(state.draft.name)).assertIsEnabled()
        composeRule.onNodeWithText(text(R.string.mb_profile_model)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_profile_temperature)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_profile_save)).assertIsNotEnabled()
    }

    @Test
    fun aChangedProfile_saves() {
        val state = editing(ProfileEditorMode.Edit, editableIndex())
        show(state.copy(draft = state.draft.copy(model = "other-model")))
        composeRule.onNodeWithText(text(R.string.mb_profile_save)).performClick()
        assertEquals(1, saves)
    }

    @Test
    fun connectionAndPromptOpenTheirChoices() {
        show(editing(ProfileEditorMode.Edit, editableIndex()))
        composeRule.onNodeWithText(text(R.string.mb_profile_connection)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_profile_prompt)).performScrollTo().performClick()
        assertEquals(listOf(ProfileEditorPicker.Connection, ProfileEditorPicker.Prompt), pickers)
    }

    @Test
    fun theBuiltInProfile_locksNameAndConnection_withNoDelete() {
        val index = setup.profiles.indexOfFirst { it.builtin }
        show(editing(ProfileEditorMode.Edit, index))
        // A disabled text field has no SetText action; its text is still its EditableText.
        composeRule.onNodeWithText(setup.profiles[index].name).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.mb_profile_connection)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.mb_profile_prompt)).assertIsEnabled()
        composeRule.onNodeWithText(text(R.string.mb_profile_builtin)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.mb_profile_more)).assertCountEquals(0)
    }

    @Test
    fun aReadOnlyProfile_offersFullSillyTavern() {
        val index = setup.profiles.indexOfFirst { it.lock != null }
        show(editing(ProfileEditorMode.Edit, index))
        composeRule.onNodeWithText(text(R.string.mb_profile_connection)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.mb_profile_edit_in_full)).performScrollTo().performClick()
        assertEquals(1, full)
    }

    @Test
    fun deleteIsInTheMenu() {
        show(editing(ProfileEditorMode.Edit, editableIndex()))
        composeRule.onNodeWithContentDescription(text(R.string.mb_profile_more)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_profiles_delete)).performClick()
        assertEquals(1, deletes)
    }

    @Test
    fun aNewProfile_canSaveAtOnce() {
        show(editing(ProfileEditorMode.New, editableIndex()))
        // The title, and the name field filled with the same words.
        composeRule.onNode(hasText(text(R.string.mb_profile_new_title)) and !hasSetTextAction()).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.mb_profile_new_title)) and hasSetTextAction()).assertIsEnabled()
        composeRule.onNodeWithText(text(R.string.mb_profile_save)).assertIsEnabled()
    }

    @Test
    fun theDeleteDialog_namesTheProfile() {
        val state = editing(ProfileEditorMode.Edit, editableIndex())
        show(state.copy(confirmDelete = true))
        composeRule.onNodeWithText(text(R.string.mb_profiles_delete_warning, state.source.name)).assertIsDisplayed()
    }

    @Test
    fun goneSaysSo() {
        show(ProfileEditorUiState.Gone)
        composeRule.onNodeWithText(text(R.string.mb_profile_gone)).assertIsDisplayed()
    }
}
