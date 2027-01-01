package com.tiffles.travelingtavern.ui.settings.pictures

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.pictures.MomentDescriber
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.PictureShape
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileActions
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileContent
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileDialog
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileDraft
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileProblem
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileUiState
import com.tiffles.travelingtavern.ui.settings.pictures.models.PictureModelsActions
import com.tiffles.travelingtavern.ui.settings.pictures.models.PictureModelsContent
import com.tiffles.travelingtavern.ui.settings.pictures.models.PictureModelsUiState
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Image generation: the profiles, the editor with its sheets, menu and dialogs, and the models. */
@RunWith(AndroidJUnit4::class)
class PictureContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any?>()
    private val keyField = TextFieldState()
    private val seedream = PictureModel("s/seedream", "Seedream 4.5", takesPortrait = true)
    private val words = PictureModel("r/recraft", "Recraft V2", takesPortrait = false)

    private fun string(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(string(id, *args))
    private fun icon(id: Int) = composeRule.onNodeWithContentDescription(string(id))
    private fun show(content: @Composable () -> Unit) = composeRule.setContent { TravelingTavernTheme { content() } }

    // The page

    private fun showPage(settings: PictureSettings) = show {
        PictureSettingsContent(PictureSettingsUiState.Content(settings), PictureSettingsActions(onOpenProfile = { calls += it }))
    }

    @Test
    fun withoutProfiles_thereIsOnlyNewProfile() {
        showPage(PictureSettings())
        text(R.string.pictures_new_profile).performClick()
        assertEquals(listOf(null), calls)
        icon(R.string.pictures_info_profile).performClick()
        text(R.string.pictures_info_profile_what).assertIsDisplayed()
    }

    @Test
    fun threeProfiles_sayWhoMakesThePictures_andOpen() {
        showPage(
            PictureSettings(
                profiles = listOf(
                    PictureProfile("a", "OpenRouter", PictureService.OpenRouter, seedream),
                    PictureProfile("b", "Fast", PictureService.OpenRouter, words),
                    PictureProfile("c", "Good", PictureService.Google, seedream)
                ),
                defaultId = "a"
            )
        )
        composeRule.onNodeWithText("Seedream 4.5 · " + string(R.string.pictures_used_by_default)).assertIsDisplayed()
        composeRule.onNodeWithText("Google AI Studio · Seedream 4.5").assertIsDisplayed()
        composeRule.onNodeWithText("OpenRouter · Recraft V2").performClick()
        assertEquals(listOf("b"), calls)
    }

    @Test
    fun twentyProfiles_haveNoNewProfile() {
        showPage(PictureSettings(profiles = List(20) { PictureProfile("$it", "P$it", PictureService.Google, seedream) }))
        text(R.string.pictures_new_profile).assertDoesNotExist()
    }

    @Test
    fun thePageWithoutSillyTavern_hasNoNewProfile() {
        show { PictureSettingsContent(PictureSettingsUiState.Error(PageError.AuthFailed), PictureSettingsActions()) }
        text(R.string.pictures_new_profile).assertDoesNotExist()
    }

    @Test
    fun tooOld_showsOnlyThat() {
        showPage(PictureSettings(isSupported = false))
        text(R.string.pictures_too_old).assertIsDisplayed()
        text(R.string.pictures_new_profile).assertDoesNotExist()
    }

    @Test
    fun aNewerAppsProfiles_showOnlyThat() {
        showPage(PictureSettings(isNewer = true))
        text(R.string.app_prompt_newer).assertIsDisplayed()
        text(R.string.pictures_new_profile).assertDoesNotExist()
    }

    // The editor

    private fun showEditor(state: PictureProfileUiState) = show {
        PictureProfileContent(
            state,
            keyField,
            PictureProfileActions(
                onService = { calls += it },
                onOpenModels = { calls += "models of $it" },
                onShape = { calls += it },
                onDescriber = { calls += it },
                serverError = VoiceServerErrorActions(onOpenFullSillyTavern = { calls += "full" }),
                onSave = { calls += "save" },
                onUseByDefault = { calls += "default" },
                onDuplicate = { calls += "duplicate" },
                onDelete = { calls += "delete" },
                onConfirmDelete = { calls += "confirm" },
                onDiscard = { calls += "discard" },
                onCloseDialog = { calls += "close" }
            )
        )
    }

    private val filledIn = PictureProfileUiState.Content(
        PictureProfileDraft("Fast", PictureService.OpenRouter, seedream), savedName = "Fast", canDuplicate = true, hasSavedKey = true
    )

    @Test
    fun aNewProfile_hasNameAndServiceOnly_andNoMenu() {
        showEditor(PictureProfileUiState.Content())
        text(R.string.voice_model_choose).assertDoesNotExist()
        text(R.string.picture_shape_tall).assertDoesNotExist()
        icon(R.string.picture_profile_more).assertDoesNotExist()
        text(R.string.voice_save).assertIsNotEnabled()
        icon(R.string.voice_service_field, R.string.voice_service_label, R.string.voice_service_choose).performClick()
        text(R.string.picture_service_openrouter_about).assertIsDisplayed()
        composeRule.onNodeWithText("Google AI Studio").performClick()
        assertEquals(listOf(PictureService.Google), calls)
    }

    private fun icon(id: Int, vararg texts: Int) = composeRule.onNodeWithContentDescription(string(id, *texts.map { string(it) }.toTypedArray()))

    @Test
    fun aFilledInProfile_canBeSaved() {
        showEditor(filledIn)
        text(R.string.voice_key_saved).assertIsDisplayed()
        text(R.string.picture_model_portrait).performScrollTo().assertIsDisplayed()
        text(R.string.picture_shape_wide).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(string(R.string.voice_service_field, string(R.string.voice_model), "Seedream 4.5"))
            .performScrollTo().performClick()
        text(R.string.voice_save).performClick()
        assertEquals(listOf(PictureShape.Wide, "models of OpenRouter", "save"), calls)
    }

    @Test
    fun withoutAKey_saveWaitsForATypedOne() {
        showEditor(filledIn.copy(draft = filledIn.draft.copy(service = PictureService.Google, model = words), hasSavedKey = false))
        text(R.string.picture_model_words_detail).performScrollTo().assertIsDisplayed()
        text(R.string.voice_save).assertIsNotEnabled()
        composeRule.runOnIdle { keyField.setTextAndPlaceCursorAtEnd("made-up") }
        text(R.string.voice_save).assertIsEnabled()
    }

    @Test
    fun theMenu_ofOneThatIsNotTheDefault() {
        showEditor(filledIn)
        listOf(R.string.picture_profile_use_by_default, R.string.picture_profile_duplicate, R.string.picture_profile_delete).forEach {
            icon(R.string.picture_profile_more).performClick()
            text(it).performClick()
        }
        assertEquals(listOf("default", "duplicate", "delete"), calls)
    }

    @Test
    fun theMenu_ofTheDefault_withNoRoomForMore() {
        showEditor(filledIn.copy(isDefault = true, canDuplicate = false))
        icon(R.string.picture_profile_more).performClick()
        text(R.string.picture_profile_use_by_default).assertDoesNotExist()
        text(R.string.picture_profile_duplicate).assertDoesNotExist()
        text(R.string.picture_profile_delete).assertIsDisplayed()
    }

    @Test
    fun theKeysInfo_opens() {
        showEditor(filledIn)
        icon(R.string.voice_info_key).performClick()
        text(R.string.voice_info_key_shared).assertIsDisplayed()
    }

    @Test
    fun theArtStylesInfo_opens() {
        showEditor(filledIn)
        icon(R.string.picture_style).performScrollTo().performClick()
        text(R.string.picture_info_style).assertIsDisplayed()
    }

    @Test
    fun aTakenName_saysSo() {
        showEditor(filledIn.copy(problem = PictureProfileProblem.NameTaken))
        text(R.string.picture_profile_name_taken).assertIsDisplayed()
    }

    @Test
    fun aFailedDelete_saysSo() {
        showEditor(filledIn.copy(problem = PictureProfileProblem.NotDeleted))
        text(R.string.picture_profile_not_deleted).assertIsDisplayed()
    }

    @Test
    fun deleting_asksFirst() {
        showEditor(filledIn.copy(dialog = PictureProfileDialog.Delete))
        text(R.string.picture_profile_delete_message, "Fast").assertIsDisplayed()
        text(R.string.picture_profile_delete).performClick()
        assertEquals(listOf("confirm"), calls)
    }

    @Test
    fun leavingWithChanges_asksFirst() {
        showEditor(filledIn.copy(dialog = PictureProfileDialog.Discard))
        text(R.string.discard_changes_keep_editing).performClick()
        text(R.string.discard_changes_discard).performClick()
        assertEquals(listOf("close", "discard"), calls)
    }

    private val cheap = MomentDescriber("d1", "Cheap one")

    @Test
    fun whoDescribes_isTheChatsAiUntilAnotherIsPicked() {
        showEditor(filledIn.copy(describers = listOf(cheap)))
        composeRule.onNodeWithContentDescription(string(R.string.voice_service_field, string(R.string.picture_describer), string(R.string.picture_describer_chat_ai)))
            .performScrollTo().performClick()
        composeRule.onNodeWithText("Cheap one").performClick()
        assertEquals(listOf<Any?>("d1"), calls)
        icon(R.string.picture_info_describer).performScrollTo().performClick()
        text(R.string.picture_info_describer_what).assertIsDisplayed()
    }

    @Test
    fun aConnectionProfileThatIsGone_isSaid() {
        showEditor(filledIn.copy(draft = filledIn.draft.copy(describer = "d1")))
        text(R.string.picture_describer_gone).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun fullSillyTavernsSetup_hasNoKeyModelOrShape_andCanBeSaved() {
        showEditor(PictureProfileUiState.Content(PictureProfileDraft("Mine", PictureService.FullSillyTavern)))
        text(R.string.picture_full_setup).performScrollTo().assertIsDisplayed()
        text(R.string.picture_open_full).performScrollTo().performClick()
        listOf(R.string.voice_model_choose, R.string.picture_shape_tall, R.string.voice_key_saved).forEach { text(it).assertDoesNotExist() }
        text(R.string.voice_save).assertIsEnabled().performClick()
        assertEquals(listOf<Any?>("full", "save"), calls)
    }

    // The prompts

    @Test
    fun thePrompts_sayWhatWasEdited_andOpen() {
        show {
            PictureSettingsContent(
                PictureSettingsUiState.Content(PictureSettings(), editedPrompts = setOf(AppPromptKind.Selfie)),
                PictureSettingsActions(onOpenPrompt = { calls += it })
            )
        }
        composeRule.onNodeWithText(string(R.string.picture_prompt_selfie_detail) + " · " + string(R.string.app_prompts_edited)).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.picture_prompt_scene_detail) + " · " + string(R.string.app_prompts_original)).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.picture_prompt_moment_detail), substring = true).performScrollTo().performClick()
        assertEquals(listOf<Any?>(AppPromptKind.Selfie, AppPromptKind.ScenePicture, AppPromptKind.Moment), calls)
    }

    // The models

    private fun showModels(state: PictureModelsUiState, currentId: String? = null) = show {
        PictureModelsContent(
            state,
            currentId,
            PictureModelsActions(onPick = { calls += it }, onRetry = { calls += "retry" }, onSave = { calls += it })
        )
    }

    @Test
    fun theModels_inTwoGroups() {
        showModels(PictureModelsUiState.Content(listOf(seedream, words)), currentId = seedream.id)
        text(R.string.picture_model_portrait).assertIsDisplayed()
        text(R.string.picture_model_words).assertIsDisplayed()
        text(R.string.picture_model_prices).assertIsDisplayed()
        composeRule.onNodeWithText("Seedream 4.5").assertIsSelected()
        composeRule.onNodeWithText("Recraft V2").performClick()
        text(R.string.voice_save).performClick()
        assertEquals(listOf("r/recraft", seedream), calls)
        icon(R.string.picture_info_portrait).performClick()
        text(R.string.picture_info_portrait_what).assertIsDisplayed()
    }

    @Test
    fun modelsLoading_haveNoSave() {
        showModels(PictureModelsUiState.Loading)
        text(R.string.voice_save).assertDoesNotExist()
    }

    @Test
    fun modelsThatFailed_haveRetry() {
        showModels(PictureModelsUiState.Failed)
        text(R.string.voice_models_failed).assertIsDisplayed()
        text(R.string.voice_retry).performClick()
        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun aSearchWithoutResults_saysSo_andNothingPickedCantBeSaved() {
        showModels(PictureModelsUiState.Content(listOf(seedream), query = "zzz"))
        text(R.string.picture_model_nothing_found).assertIsDisplayed()
        text(R.string.picture_model_prices).assertDoesNotExist()
        text(R.string.voice_save).assertIsNotEnabled()
    }
}
