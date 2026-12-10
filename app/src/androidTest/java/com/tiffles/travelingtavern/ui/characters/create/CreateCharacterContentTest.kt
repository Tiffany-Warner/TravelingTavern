package com.tiffles.travelingtavern.ui.characters.create

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CreateCharacterContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private var saved = 0
    private var backs = 0
    private var discarded = 0
    private var keptEditing = 0
    private var picks = 0
    private var lastForm: CharacterForm? = null
    private var retries = 0
    private var lorebookOpens = 0

    private fun show(state: CreateCharacterUiState) {
        composeRule.setContent {
            TravelingTavernTheme {
                CreateCharacterContent(
                    uiState = state,
                    onBack = { backs++ },
                    onFormChange = { lastForm = it },
                    onChangePicture = { picks++ },
                    onSave = { saved++ },
                    onDiscard = { discarded++ },
                    onKeepEditing = { keptEditing++ },
                    onRetryLoad = { retries++ },
                    onOpenLorebooks = { lorebookOpens++ }
                )
            }
        }
    }

    private fun saveButton() = composeRule.onNodeWithText(string(R.string.create_character_save))

    @Test
    fun emptyForm_showsFields_andSaveIsDisabled() {
        show(CreateCharacterUiState())

        composeRule.onNodeWithText(string(R.string.create_character_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.create_character_name)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.create_character_description)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.create_character_first_message)).assertIsDisplayed()
        saveButton().assertIsNotEnabled()
    }

    @Test
    fun createName_isEnabled_withoutTheEditHint() {
        show(CreateCharacterUiState())

        composeRule.onNodeWithText(string(R.string.create_character_name)).assertIsEnabled()
        composeRule.onNodeWithText(string(R.string.edit_character_name_locked)).assertDoesNotExist()
    }

    @Test
    fun typingANameReportsTheForm() {
        show(CreateCharacterUiState())

        composeRule.onNodeWithText(string(R.string.create_character_name)).performTextInput("Ash")

        assertEquals(CharacterForm(name = "Ash"), lastForm)
    }

    @Test
    fun usableName_enablesSave_andTapSaves() {
        show(CreateCharacterUiState(form = CharacterForm(name = "Ash")))

        saveButton().assertIsEnabled().performClick()

        assertEquals(1, saved)
    }

    @Test
    fun generating_disablesSave() {
        show(CreateCharacterUiState(form = CharacterForm(name = "Ash"), isGenerating = true))

        saveButton().assertIsNotEnabled()
    }

    @Test
    fun saving_showsProgressInsteadOfSave() {
        show(CreateCharacterUiState(form = CharacterForm(name = "Ash"), isSaving = true))

        composeRule.onNodeWithContentDescription(string(R.string.create_character_saving)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.create_character_save)).assertDoesNotExist()
    }

    @Test
    fun nameSillyTavernChanges_showsTheSavedAsHint() {
        show(CreateCharacterUiState(form = CharacterForm(name = "Who?")))

        composeRule.onNodeWithText(string(R.string.create_character_saved_as, "Who")).assertIsDisplayed()
    }

    @Test
    fun errors_showTheirInlineMessage() {
        show(CreateCharacterUiState(form = CharacterForm(name = "Ash"), error = CreateCharacterError.MaybeSaved))

        composeRule.onNodeWithText(string(R.string.create_character_maybe_saved)).assertIsDisplayed()
        saveButton().assertIsEnabled()
    }

    @Test
    fun failedError_showsTryAgain() {
        show(CreateCharacterUiState(form = CharacterForm(name = "Ash"), error = CreateCharacterError.Failed))

        composeRule.onNodeWithText(string(R.string.create_character_failed)).assertIsDisplayed()
    }

    @Test
    fun discardDialog_discardsOrKeepsEditing() {
        show(CreateCharacterUiState(form = CharacterForm(name = "Ash"), showDiscard = true))

        composeRule.onNodeWithText(string(R.string.create_character_discard_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.discard_changes_keep_editing)).performClick()
        composeRule.onNodeWithText(string(R.string.discard_changes_discard)).performClick()

        assertEquals(1, keptEditing)
        assertEquals(1, discarded)
    }

    @Test
    fun backAndPictureButtons_callBack() {
        show(CreateCharacterUiState(pictureUri = "content://test/picture"))

        composeRule.onNodeWithContentDescription(string(R.string.chat_back)).performClick()
        composeRule.onNodeWithText(string(R.string.create_character_change_picture)).performClick()

        assertEquals(1, backs)
        assertEquals(1, picks)
    }

    @Test
    fun noPicture_offersChoosePicture() {
        show(CreateCharacterUiState())

        composeRule.onNodeWithText(string(R.string.create_character_picture)).performClick()

        assertEquals(1, picks)
    }

    // Edit mode

    private val card = CharacterForm(name = "Seraphina", description = "Guards the glade.", firstMessage = "Welcome back.")

    private fun editing(form: CharacterForm = card, load: CardLoad = CardLoad.Loaded) =
        CreateCharacterUiState(form = form, editingId = "Seraphina.png", load = load, original = card)

    @Test
    fun editLoading_showsNoFields() {
        show(CreateCharacterUiState(editingId = "Seraphina.png", load = CardLoad.Loading))

        composeRule.onNodeWithText(string(R.string.edit_character_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.edit_character_loading)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.create_character_name)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.create_character_description)).assertDoesNotExist()
        saveButton().assertDoesNotExist()
    }

    @Test
    fun editLoadFailed_saysSo_andRetryCallsBack() {
        show(CreateCharacterUiState(editingId = "Seraphina.png", load = CardLoad.Failed))

        composeRule.onNodeWithText(string(R.string.edit_character_load_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.edit_character_retry)).performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithText(string(R.string.create_character_name)).assertDoesNotExist()
    }

    @Test
    fun editLoaded_showsTitleCurrentNameAndFirstMessageHint() {
        show(editing())

        composeRule.onNodeWithText(string(R.string.edit_character_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Seraphina").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.edit_character_first_message_hint)).assertIsDisplayed()
    }

    @Test
    fun editName_isDisabled_andSaysWhy() {
        show(editing())

        composeRule.onNodeWithText("Seraphina").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.edit_character_name_locked)).assertIsDisplayed()
    }

    @Test
    fun editSave_isDisabledWithoutChanges() {
        show(editing())
        saveButton().assertIsNotEnabled()
    }

    @Test
    fun editSave_isEnabledAfterAnEdit() {
        show(editing(form = card.copy(firstMessage = "Welcome back, traveler.")))

        saveButton().assertIsEnabled()
        saveButton().performClick()
        assertEquals(1, saved)
    }

    @Test
    fun editTypingReportsTheForm() {
        show(editing())

        composeRule.onNodeWithText("Guards the glade.").performTextInput(" Still does.")
        composeRule.waitForIdle()
        assertEquals("Guards the glade. Still does.", lastForm?.description)
    }

    @Test
    fun editDiscardDialog_saysDiscardChanges() {
        show(editing(form = card.copy(description = "Changed.")).copy(showDiscard = true))

        composeRule.onNodeWithText(string(R.string.discard_changes_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.discard_changes_discard)).performClick()
        assertEquals(1, discarded)
    }

    // Lorebooks row

    @Test
    fun edit_showsTheLorebooksRow_andTapOpensIt() {
        show(editing())

        composeRule.onNodeWithText(string(R.string.character_lorebooks_row_hint)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.character_lorebooks_row)).performClick()

        assertEquals(1, lorebookOpens)
    }

    @Test
    fun create_hasNoLorebooksRow() {
        show(CreateCharacterUiState())

        composeRule.onNodeWithText(string(R.string.character_lorebooks_row_hint)).assertDoesNotExist()
    }
}
