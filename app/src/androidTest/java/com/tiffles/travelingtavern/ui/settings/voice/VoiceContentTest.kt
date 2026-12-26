package com.tiffles.travelingtavern.ui.settings.voice

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceModel
import com.tiffles.travelingtavern.domain.model.voice.VoiceQuality
import com.tiffles.travelingtavern.domain.model.voice.VoiceSampleFrom
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServiceActions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Voice pages: Voice, Your voice notes, Character voices, and the list of voices. */
@RunWith(AndroidJUnit4::class)
class VoiceContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any?>()
    private val keyField = TextFieldState()

    private fun string(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(string(id, *args))
    private fun show(content: @Composable () -> Unit) = composeRule.setContent { TravelingTavernTheme { content() } }

    // Voice

    private fun showVoice(state: VoiceSettingsUiState) = show {
        VoiceSettingsContent(
            state,
            VoiceSettingsActions(
                onOpenCharacterVoices = { calls += "characters" },
                onOpenVoiceForEveryone = { calls += "everyone" },
                onUseThisPhone = { calls += "phone" },
                onOpenTextService = { calls += "service" },
                onOpenPrompt = { calls += "prompt" },
                serverError = VoiceServerErrorActions(onRetry = { calls += "retry" })
            )
        )
    }

    @Test
    fun voice_beforeItIsSetUp_hasOneRow() {
        showVoice(VoiceSettingsUiState.Content(VoiceService.None))
        text(R.string.voice_characters_not_set_up).assertIsDisplayed().performClick()
        assertEquals(listOf<Any?>("characters"), calls)
        text(R.string.voice_everyone_title).assertDoesNotExist()
    }

    @Test
    fun voice_onceSetUp_namesTheVoiceForEveryone() {
        showVoice(VoiceSettingsUiState.Content(VoiceService.ThisPhone, everyone = voices[1]))
        text(R.string.voice_everyone_detail, string(R.string.voice_name, 2)).assertIsDisplayed().performClick()
        assertEquals(listOf<Any?>("everyone"), calls)
    }

    @Test
    fun voice_withoutSillyTavern_offersRetry() {
        showVoice(VoiceSettingsUiState.Error(PageError.Unreachable))
        text(R.string.webview_retry).performClick()
        assertEquals(listOf<Any?>("retry"), calls)
        text(R.string.voice_characters_title).assertDoesNotExist()
    }

    private fun showYours(yours: YourVoiceNotesState, isPromptEdited: Boolean? = false) =
        showVoice(VoiceSettingsUiState.Content(VoiceService.None, yours = yours, isPromptEdited = isPromptEdited))

    @Test
    fun yourVoiceNotes_withThisPhone() {
        showYours(YourVoiceNotesState())
        text(R.string.voice_yours_phone_detail).assertIsSelected()
        text(R.string.voice_yours_service_detail).assertIsNotSelected().performClick()
        text(R.string.voice_yours_phone_detail).performClick()
        assertEquals(listOf<Any?>("service", "phone"), calls)
    }

    @Test
    fun yourVoiceNotes_withAService_namesIt_andOpensItsPage() {
        showYours(YourVoiceNotesState(TextService.OpenAi, problem = VoiceSaveProblem.Failed))
        text(R.string.voice_save_failed).assertIsDisplayed()
        text(R.string.voice_openai).assertIsSelected().performClick()
        text(R.string.voice_yours_phone_detail).assertIsNotSelected()
        assertEquals(listOf<Any?>("service"), calls)
    }

    @Test
    fun yourVoiceNotes_saving_waits() {
        showYours(YourVoiceNotesState(TextService.OpenAi, isSaving = true))
        text(R.string.voice_openai).assertIsNotEnabled()
        text(R.string.voice_yours_phone_detail).assertIsNotEnabled()
    }

    @Test
    fun yourVoiceNotes_infoSaysWhoHearsYou() {
        showYours(YourVoiceNotesState())
        composeRule.onNodeWithContentDescription(string(R.string.voice_info_yours)).performClick()
        text(R.string.voice_info_yours).assertIsDisplayed()
        text(R.string.voice_info_yours_ai).assertExists()
        composeRule.onNodeWithText(string(R.string.voice_info_yours_phone_label) + string(R.string.voice_info_yours_phone)).assertExists()
        composeRule.onNodeWithText(string(R.string.voice_info_yours_service_label) + string(R.string.voice_info_yours_service)).assertExists()
        text(R.string.voice_info_yours_wrong).assertExists()
    }

    @Test
    fun prompt_originalOpensItsEditor() {
        showYours(YourVoiceNotesState())
        text(R.string.app_prompts_original).performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf<Any?>("prompt"), calls)
    }

    @Test
    fun prompt_edited() {
        showYours(YourVoiceNotesState(), isPromptEdited = true)
        text(R.string.app_prompts_edited).performScrollTo().assertIsDisplayed()
    }

    // Your voice notes

    private fun showTextService(state: TextServiceUiState) = show {
        TextServiceContent(state, keyField, TextServiceActions(onPick = { calls += it }, onUse = { calls += "use" }))
    }

    @Test
    fun textService_startsWithNone_andListsFour() {
        showTextService(TextServiceUiState.Content())
        text(R.string.voice_yours_page_detail).assertIsDisplayed()
        text(R.string.voice_key).assertDoesNotExist()
        text(R.string.voice_yours_use).assertIsNotEnabled()
        val field = string(R.string.voice_service_field, string(R.string.voice_service_label), string(R.string.voice_service_choose))
        composeRule.onNodeWithContentDescription(field).performClick()
        listOf(R.string.voice_elevenlabs, R.string.voice_groq, R.string.voice_mistral, R.string.voice_openai).forEach { text(it).assertExists() }
        text(R.string.voice_mistral).performClick()
        assertEquals(listOf<Any?>(TextService.Mistral), calls)
    }

    @Test
    fun textService_needsAKey() {
        showTextService(TextServiceUiState.Content(TextService.Groq))
        text(R.string.voice_key_saved).assertDoesNotExist()
        text(R.string.voice_yours_use).assertIsNotEnabled()
        composeRule.runOnIdle { keyField.setTextAndPlaceCursorAtEnd("abc") }
        text(R.string.voice_yours_use).assertIsEnabled().performClick()
        assertEquals(listOf<Any?>("use"), calls)
    }

    @Test
    fun textService_withASavedKey_andNotSaved() {
        showTextService(TextServiceUiState.Content(TextService.ElevenLabs, hasSavedKey = true, problem = VoiceSaveProblem.Failed))
        text(R.string.voice_key_saved).assertIsDisplayed()
        text(R.string.voice_save_failed).assertIsDisplayed()
        text(R.string.voice_yours_use).assertIsEnabled()
    }

    @Test
    fun textService_saving_waits() {
        showTextService(TextServiceUiState.Content(TextService.ElevenLabs, hasSavedKey = true, isSaving = true))
        text(R.string.voice_yours_use).assertIsNotEnabled()
    }

    @Test
    fun textService_keyInfo_saysWhenTheChatsUseItToo() {
        showTextService(TextServiceUiState.Content(TextService.Mistral))
        composeRule.onNodeWithContentDescription(string(R.string.voice_info_key)).performClick()
        text(R.string.voice_info_key_what).assertExists()
        text(R.string.voice_info_key_where).assertExists()
        text(R.string.voice_info_key_shared).assertExists()
    }

    @Test
    fun textService_keyInfo_forElevenLabs() {
        showTextService(TextServiceUiState.Content(TextService.ElevenLabs))
        composeRule.onNodeWithContentDescription(string(R.string.voice_info_key)).performClick()
        text(R.string.voice_info_key_where).assertExists()
        text(R.string.voice_info_key_shared).assertDoesNotExist()
    }

    // Character voices

    private fun showCharacterVoices(state: CharacterVoicesUiState) = show {
        CharacterVoicesContent(
            state,
            keyField,
            CharacterVoicesActions(
                onShow = { calls += it },
                onUseThisPhone = { calls += "use" },
                onRetryVoices = { calls += "retry" },
                service = VoiceServiceActions(
                    onPickService = { calls += it },
                    onChange = { calls += it },
                    onRetryModels = { calls += "models" },
                    onConnect = { calls += "connect" },
                    onCancel = { calls += "cancel" }
                )
            )
        )
    }

    @Test
    fun characterVoices_none_hasNoButton() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceSource.None, VoiceService.None, PhoneVoicesState.Ready))
        text(R.string.voice_none).assertIsSelected()
        text(R.string.voice_use_this_phone).assertDoesNotExist()
        text(R.string.voice_this_phone).assertIsNotSelected().performClick()
        assertEquals(listOf<Any?>(VoiceSource.ThisPhone), calls)
    }

    @Test
    fun characterVoices_thisPhone_waitsForItsButton() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceSource.ThisPhone, VoiceService.None, PhoneVoicesState.Ready))
        text(R.string.voice_phone_detail).assertIsDisplayed()
        text(R.string.voice_phone_other_phones).assertIsDisplayed()
        text(R.string.voice_use_this_phone).assertIsEnabled().performClick()
        assertEquals(listOf<Any?>("use"), calls)
    }

    @Test
    fun characterVoices_inUse_hasNothingLeftToTap() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceSource.ThisPhone, VoiceService.ThisPhone, PhoneVoicesState.Ready))
        text(R.string.voice_this_phone).assertIsSelected()
        text(R.string.voice_use_this_phone).assertDoesNotExist()
    }

    @Test
    fun characterVoices_saving_andNotSaved() {
        showCharacterVoices(
            CharacterVoicesUiState.Content(
                VoiceSource.ThisPhone, VoiceService.None, PhoneVoicesState.Ready, isSaving = true, problem = VoiceSaveProblem.Failed
            )
        )
        text(R.string.voice_save_failed).assertIsDisplayed()
        text(R.string.voice_use_this_phone).assertIsNotEnabled()
        text(R.string.voice_none).assertIsNotEnabled()
    }

    @Test
    fun characterVoices_aPhoneWithoutVoices_pointsToItsSettings() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceSource.ThisPhone, VoiceService.None, PhoneVoicesState.None))
        text(R.string.voice_phone_none).assertIsDisplayed()
        text(R.string.voice_phone_settings).assertIsDisplayed()
        text(R.string.voice_use_this_phone).assertDoesNotExist()
    }

    @Test
    fun characterVoices_notLoaded_canBeTriedAgain() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceSource.ThisPhone, VoiceService.None, PhoneVoicesState.Failed))
        text(R.string.voice_load_failed).assertIsDisplayed()
        text(R.string.voice_retry).performClick()
        assertEquals(listOf<Any?>("retry"), calls)
    }

    // A voice service

    private fun showService(service: VoiceServiceState, problem: VoiceSaveProblem? = null) =
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceSource.Service, VoiceService.None, service = service, problem = problem))

    private fun button(id: Int) = composeRule.onNode(hasText(string(id)) and hasClickAction())

    @Test
    fun service_nothingPicked_offersTheFour() {
        showService(VoiceServiceState())
        text(R.string.voice_connect).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.voice_service_field, string(R.string.voice_service_label), string(R.string.voice_service_choose)))
            .performClick()
        listOf(R.string.voice_elevenlabs, R.string.voice_openrouter, R.string.voice_other).forEach { text(it).assertIsDisplayed() }
        text(R.string.voice_kokoro_about).performClick()
        assertEquals(listOf<Any?>(VoiceService.Kokoro), calls)
    }

    @Test
    fun service_elevenLabs_connectsOnceThereIsAKey() {
        showService(VoiceServiceState(VoiceService.ElevenLabs))
        button(R.string.voice_connect).assertIsNotEnabled()
        text(R.string.voice_key_saved).assertDoesNotExist()
        text(R.string.voice_quality_fast).assertIsSelected()
        text(R.string.voice_quality_natural).performClick()
        composeRule.runOnIdle { keyField.setTextAndPlaceCursorAtEnd("typed") }
        button(R.string.voice_connect).assertIsEnabled().performClick()
        assertEquals(listOf(VoiceServiceForm(quality = VoiceQuality.Natural), "connect"), calls)
        // The test still finds the typed text; that it is a password field is what puts dots on the screen.
        composeRule.onNodeWithText("typed").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
    }

    @Test
    fun service_openRouter_withASavedKey_andItsModel() {
        val models = VoiceModelsState.Loaded(listOf(VoiceModel("a", "Model A", hasVoices = true), VoiceModel("b", "Model B", hasVoices = false)))
        showService(VoiceServiceState(VoiceService.OpenRouter, VoiceServiceForm(model = "a"), hasSavedKey = true, models = models))
        text(R.string.voice_key_saved).assertIsDisplayed()
        text(R.string.voice_key_replace).assertExists()
        button(R.string.voice_connect).assertIsEnabled()
        composeRule.onNodeWithContentDescription(string(R.string.voice_service_field, string(R.string.voice_model), "Model A")).performClick()
        composeRule.onNodeWithText("Model B").performClick()
        assertEquals(listOf<Any?>(VoiceServiceForm(model = "b")), calls)
    }

    @Test
    fun service_openRouter_modelsNotLoaded_hasRetry() {
        showService(VoiceServiceState(VoiceService.OpenRouter, hasSavedKey = true, models = VoiceModelsState.Failed))
        text(R.string.voice_models_failed).assertIsDisplayed()
        text(R.string.voice_retry).performClick()
        button(R.string.voice_connect).assertIsNotEnabled()
        assertEquals(listOf<Any?>("models"), calls)
    }

    @Test
    fun service_openRouter_aModelWithoutVoices_asksForNames() {
        val models = VoiceModelsState.Loaded(listOf(VoiceModel("b", "Model B", hasVoices = false)))
        showService(VoiceServiceState(VoiceService.OpenRouter, VoiceServiceForm(model = "b"), hasSavedKey = true, models = models))
        text(R.string.voice_names_hint).assertExists()
        button(R.string.voice_connect).assertIsNotEnabled()
    }

    @Test
    fun service_kokoro_explainsItsAddress() {
        showService(VoiceServiceState(VoiceService.Kokoro, VoiceServiceForm(kokoroAddress = "192.0.2.1:8880")), VoiceSaveProblem.NotLocal)
        composeRule.onNodeWithText("192.0.2.1:8880").assertIsDisplayed()
        text(R.string.voice_kokoro_setup).assertIsDisplayed()
        text(R.string.voice_kokoro_not_local).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.voice_info_address)).performClick()
        text(R.string.voice_info_kokoro_docker).assertIsDisplayed()
    }

    @Test
    fun service_other_hasFourFields_andTheirInfo() {
        showService(VoiceServiceState(VoiceService.Other), VoiceSaveProblem.NotConnected(VoiceService.Other))
        listOf(R.string.voice_address_hint, R.string.voice_key_paste, R.string.voice_model_name, R.string.voice_names_hint).forEach { text(it).assertExists() }
        text(R.string.voice_check_key_address).assertIsDisplayed()
        text(R.string.voice_check_blocked).assertDoesNotExist()
        button(R.string.voice_connect).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(string(R.string.voice_info_key)).performScrollTo().performClick()
        text(R.string.voice_info_key_where).assertIsDisplayed()
    }

    @Test
    fun service_other_anAddressThatMayBeBlocked_addsAHintToTheError() {
        showService(VoiceServiceState(VoiceService.Other), VoiceSaveProblem.NotConnected(VoiceService.Other, maybeBlocked = true))
        text(R.string.voice_check_key_address).assertIsDisplayed()
        text(R.string.voice_check_blocked).assertIsDisplayed()
    }

    @Test
    fun service_connecting_canOnlyBeCancelled() {
        showService(VoiceServiceState(VoiceService.Kokoro, VoiceServiceForm(kokoroAddress = "127.0.0.1:8880"), isConnecting = true))
        button(R.string.voice_connecting).assertIsNotEnabled()
        text(R.string.voice_none).assertIsNotEnabled()
        text(R.string.voice_connect_cancel).performClick()
        assertEquals(listOf<Any?>("cancel"), calls)
    }

    @Test
    fun list_ofAService_namesItsVoices_andWhatPlayCosts() {
        val named = listOf(Voice("k", 1, "", "Kore"), Voice("m", 2, "", "Mine", VoiceSampleFrom.Missing))
        showList(VoicePickUiState(list = VoiceList.Loaded(named, "k", named[0]), hasPaidSamples = true))
        text(R.string.voice_pick_intro_paid).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.voice_play_sample, "Kore")).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.voice_play_sample, "Mine")).assertDoesNotExist()
    }

    @Test
    fun voice_withAService_saysItIsReady() {
        showVoice(VoiceSettingsUiState.Content(VoiceService.OpenRouter, everyone = Voice("k", 1, "", "Kore")))
        text(R.string.voice_characters_ready, string(R.string.voice_openrouter)).assertIsDisplayed()
        text(R.string.voice_everyone_detail, "Kore").assertIsDisplayed()
    }

    // The list of voices

    private val voices = listOf(Voice("a", 1, "English (US)"), Voice("b", 2, "English (UK)"))

    private fun showList(state: VoicePickUiState) = show {
        VoicePickContent(
            state,
            VoicePickActions(
                onPick = { calls += it },
                onToggleSample = { calls += "sample $it" },
                onSave = { calls += "save" },
                onRetry = { calls += "retry" }
            )
        )
    }

    @Test
    fun list_forACharacter_startsWithSameAsEveryone() {
        showList(VoicePickUiState("Theo", VoiceList.Loaded(voices, selected = null, everyone = voices[1])))
        text(R.string.voice_pick_title, "Theo").assertIsDisplayed()
        text(R.string.voice_same_as_everyone).assertIsSelected().performClick()
        text(R.string.voice_name, 1).assertIsNotSelected().performClick()
        text(R.string.voice_save).performClick()
        assertEquals(listOf(null, "a", "save"), calls)
    }

    @Test
    fun list_forEveryone_hasOnlyVoices() {
        showList(VoicePickUiState(list = VoiceList.Loaded(voices, selected = "b", everyone = voices[1])))
        text(R.string.voice_everyone_title).assertIsDisplayed()
        text(R.string.voice_same_as_everyone).assertDoesNotExist()
        text(R.string.voice_name, 2).assertIsSelected()
        composeRule.onNodeWithText("English (UK)").assertIsDisplayed()
    }

    @Test
    fun list_playIsItsOwnButton_andBecomesStop() {
        showList(VoicePickUiState(list = VoiceList.Loaded(voices, "a", voices[0]), sample = VoiceSample("b", isPlaying = true)))
        composeRule.onNodeWithContentDescription(string(R.string.voice_play_sample, "Voice 1")).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.voice_stop_sample, "Voice 2")).performClick()
        assertEquals(listOf<Any?>("sample a", "sample b"), calls)
    }

    @Test
    fun list_problems_areSaidAboveSave() {
        showList(VoicePickUiState(list = VoiceList.Loaded(voices, "a", voices[0]), problem = VoicePickProblem.NotSaved))
        text(R.string.voice_save_failed).assertIsDisplayed()
        text(R.string.voice_save).assertIsEnabled()
    }

    @Test
    fun list_notLoaded_hasRetryAndNoSave() {
        showList(VoicePickUiState(list = VoiceList.Failed))
        text(R.string.voice_save).assertDoesNotExist()
        text(R.string.voice_retry).performClick()
        assertEquals(listOf<Any?>("retry"), calls)
    }

    @Test
    fun list_withoutVoices_pointsToThePhonesSettings() {
        showList(VoicePickUiState(list = VoiceList.None))
        text(R.string.voice_phone_none).assertIsDisplayed()
        text(R.string.voice_save).assertDoesNotExist()
    }
}
