package com.tiffles.travelingtavern.ui.settings.voice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Voice pages: Voice, Your voice, Character voices, and the list of voices. */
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
                onOpenDefaultVoice = { calls += "default" },
                onOpenYourVoice = { calls += "yours" },
                onOpenPrompt = { calls += it },
                onShowEmotions = { calls += it },
                serverError = VoiceServerErrorActions(onRetry = { calls += "retry" })
            )
        )
    }

    @Test
    fun voice_beforeItIsSetUp_offersToSetItUp() {
        showVoice(VoiceSettingsUiState.Content(VoiceService.None, editedPrompts = emptySet()))
        text(R.string.voice_characters_not_set_up).assertIsDisplayed()
        text(R.string.voice_set_up).assertIsDisplayed().performClick()
        text(R.string.voice_default_title).assertDoesNotExist()
        text(R.string.voice_yours_by_phone).performClick()
        text(R.string.app_prompts_original).performClick()
        text(R.string.voice_tone_prompt).assertDoesNotExist()
        text(R.string.voice_show_emotions).assertDoesNotExist()
        assertEquals(listOf<Any?>("characters", "yours", AppPromptKind.VoiceNote), calls)
    }

    @Test
    fun voice_onceSetUp_namesTheDefaultVoice() {
        showVoice(VoiceSettingsUiState.Content(VoiceService.ThisPhone, default = voices[1], toText = TextService.ElevenLabs, editedPrompts = setOf(AppPromptKind.VoiceNote)))
        text(R.string.voice_this_phone).assertIsDisplayed()
        text(R.string.voice_set_up).assertDoesNotExist()
        text(R.string.voice_default_detail, string(R.string.voice_name, 2)).assertIsDisplayed().performClick()
        text(R.string.voice_yours_by_service, string(R.string.voice_elevenlabs)).assertIsDisplayed()
        text(R.string.app_prompts_edited).assertIsDisplayed()
        assertEquals(listOf<Any?>("default"), calls)
    }

    @Test
    fun voice_thatFollowsDirections_hasATonePrompt() {
        showVoice(VoiceSettingsUiState.Content(VoiceService.ElevenLabs, hasTonePrompt = true, editedPrompts = setOf(AppPromptKind.VoiceNote)))
        text(R.string.app_prompts_original).assertIsDisplayed()
        text(R.string.voice_tone_prompt).performScrollTo().performClick()
        assertEquals(listOf<Any?>(AppPromptKind.Tone), calls)
    }

    @Test
    fun voice_thatCanAct_offersToShowTheEmotions() {
        showVoice(VoiceSettingsUiState.Content(VoiceService.OpenRouter, showsEmotions = false, editedPrompts = emptySet()))
        text(R.string.voice_tone_prompt).assertDoesNotExist()
        text(R.string.voice_show_emotions).performScrollTo().assertIsOff().performClick()
        assertEquals(listOf<Any?>(true), calls)
    }

    @Test
    fun voice_whileTheVoicesAreNotKnown_saysWhatTheDefaultIsFor() {
        showVoice(VoiceSettingsUiState.Content(VoiceService.Kokoro))
        text(R.string.voice_default_detail_unknown).assertIsDisplayed()
    }

    @Test
    fun voice_withoutSillyTavern_offersRetry() {
        showVoice(VoiceSettingsUiState.Error(PageError.Unreachable))
        text(R.string.webview_retry).performClick()
        assertEquals(listOf<Any?>("retry"), calls)
        text(R.string.voice_characters_title).assertDoesNotExist()
    }

    // Your voice

    private fun showYours(state: YourVoiceUiState) = show {
        YourVoiceContent(
            state,
            keyField,
            YourVoiceActions(
                onShow = { calls += it },
                onUseThisPhone = { calls += "phone" },
                onPick = { calls += it },
                onUseService = { calls += "service" }
            )
        )
    }

    private fun yours(service: TextService? = null, saved: TextService = TextService.ThisPhone, hasSavedKey: Boolean = false) =
        YourVoiceUiState.Content(VoiceSource.Service, saved, service, hasSavedKey)

    @Test
    fun yours_thisPhoneInUse_hasNoButton_andAChipSavesNothing() {
        showYours(YourVoiceUiState.Content(VoiceSource.ThisPhone, TextService.ThisPhone))
        text(R.string.voice_this_phone).assertIsSelected()
        text(R.string.voice_none).assertDoesNotExist()
        text(R.string.voice_yours_phone_detail).assertIsDisplayed()
        text(R.string.voice_in_use).assertIsDisplayed()
        text(R.string.voice_use_this_phone).assertDoesNotExist()
        text(R.string.voice_service).assertIsNotSelected().performClick()
        assertEquals(listOf<Any?>(VoiceSource.Service), calls)
    }

    @Test
    fun yours_thisPhoneNotInUse_waitsForItsButton() {
        showYours(YourVoiceUiState.Content(VoiceSource.ThisPhone, TextService.Groq, problem = VoiceSaveProblem.Failed))
        text(R.string.voice_in_use).assertDoesNotExist()
        text(R.string.voice_save_failed).assertIsDisplayed()
        text(R.string.voice_use_this_phone).assertIsEnabled().performClick()
        assertEquals(listOf<Any?>("phone"), calls)
    }

    @Test
    fun yours_infoSaysWhoHearsYou() {
        showYours(yours())
        composeRule.onNodeWithContentDescription(string(R.string.voice_info_yours)).performClick()
        text(R.string.voice_info_yours_ai).assertExists()
        composeRule.onNodeWithText(string(R.string.voice_info_yours_phone_label) + string(R.string.voice_info_yours_phone)).assertExists()
        composeRule.onNodeWithText(string(R.string.voice_info_yours_service_label) + string(R.string.voice_info_yours_service)).assertExists()
        text(R.string.voice_info_yours_wrong).assertExists()
    }

    @Test
    fun yours_aService_startsWithNone_andListsFour() {
        showYours(yours())
        text(R.string.voice_yours_service_detail).assertIsDisplayed()
        text(R.string.voice_in_use).assertDoesNotExist()
        text(R.string.voice_key).assertDoesNotExist()
        text(R.string.voice_yours_use).assertIsNotEnabled()
        val field = string(R.string.voice_service_field, string(R.string.voice_service_label), string(R.string.voice_service_choose))
        composeRule.onNodeWithContentDescription(field).performClick()
        listOf(R.string.voice_elevenlabs, R.string.voice_groq, R.string.voice_mistral, R.string.voice_openai).forEach { text(it).assertExists() }
        text(R.string.voice_mistral).performClick()
        assertEquals(listOf<Any?>(TextService.Mistral), calls)
    }

    @Test
    fun yours_aService_needsAKey() {
        showYours(yours(TextService.Groq))
        text(R.string.voice_key_saved).assertDoesNotExist()
        text(R.string.voice_yours_use).assertIsNotEnabled()
        composeRule.runOnIdle { keyField.setTextAndPlaceCursorAtEnd("abc") }
        text(R.string.voice_yours_use).assertIsEnabled().performClick()
        assertEquals(listOf<Any?>("service"), calls)
    }

    @Test
    fun yours_aServiceInUse_andOneThatWasNotSaved() {
        showYours(yours(TextService.ElevenLabs, saved = TextService.ElevenLabs, hasSavedKey = true).copy(problem = VoiceSaveProblem.Failed))
        text(R.string.voice_in_use).assertIsDisplayed()
        text(R.string.voice_key_saved).assertIsDisplayed()
        text(R.string.voice_save_failed).assertIsDisplayed()
        text(R.string.voice_yours_use).assertIsEnabled()
    }

    @Test
    fun yours_saving_waits() {
        showYours(yours(TextService.ElevenLabs, hasSavedKey = true).copy(isSaving = true))
        text(R.string.voice_yours_use).assertIsNotEnabled()
        text(R.string.voice_this_phone).assertIsNotEnabled()
    }

    @Test
    fun yours_keyInfo_saysWhenTheChatsUseItToo() {
        showYours(yours(TextService.Mistral))
        composeRule.onNodeWithContentDescription(string(R.string.voice_info_key)).performClick()
        listOf(R.string.voice_info_key_what, R.string.voice_info_key_where, R.string.voice_info_key_shared).forEach { text(it).assertExists() }
        text(R.string.voice_info_key_computer).assertDoesNotExist()
    }

    @Test
    fun yours_keyInfo_forElevenLabs_saysHowToSaveItOnTheComputer() {
        showYours(yours(TextService.ElevenLabs))
        composeRule.onNodeWithContentDescription(string(R.string.voice_info_key)).performClick()
        listOf(R.string.voice_info_key_where, R.string.voice_info_key_computer).forEach { text(it).assertExists() }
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
        text(R.string.voice_in_use).assertIsDisplayed()
        text(R.string.voice_use_this_phone).assertDoesNotExist()
        text(R.string.voice_this_phone).assertIsNotSelected().performClick()
        assertEquals(listOf<Any?>(VoiceSource.ThisPhone), calls)
    }

    @Test
    fun characterVoices_thisPhone_waitsForItsButton() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceSource.ThisPhone, VoiceService.None, PhoneVoicesState.Ready))
        text(R.string.voice_phone_detail).assertIsDisplayed()
        text(R.string.voice_phone_other_phones).assertIsDisplayed()
        text(R.string.voice_in_use).assertDoesNotExist()
        text(R.string.voice_use_this_phone).assertIsEnabled().performClick()
        assertEquals(listOf<Any?>("use"), calls)
    }

    @Test
    fun characterVoices_inUse_hasNothingLeftToTap() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceSource.ThisPhone, VoiceService.ThisPhone, PhoneVoicesState.Ready))
        text(R.string.voice_this_phone).assertIsSelected()
        text(R.string.voice_in_use).assertIsDisplayed()
        text(R.string.voice_use_this_phone).assertDoesNotExist()
    }

    @Test
    fun characterVoices_aServiceInUse_saysSo_butNotAnotherOneThatWasPicked() {
        var picked by mutableStateOf(VoiceService.Kokoro)
        show {
            val state = CharacterVoicesUiState.Content(VoiceSource.Service, VoiceService.Kokoro, service = VoiceServiceState(picked))
            CharacterVoicesContent(state, keyField, CharacterVoicesActions())
        }
        text(R.string.voice_in_use).assertIsDisplayed()
        picked = VoiceService.Other
        text(R.string.voice_in_use).assertDoesNotExist()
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
    fun voice_withAService_namesIt() {
        showVoice(VoiceSettingsUiState.Content(VoiceService.OpenRouter, default = Voice("k", 1, "", "Kore")))
        text(R.string.voice_openrouter).assertIsDisplayed()
        text(R.string.voice_default_detail, "Kore").assertIsDisplayed()
    }

    // The list of voices

    private val voices = listOf(Voice("a", 1, "English (US)"), Voice("b", 2, "English (UK)"))

    private fun showList(state: VoicePickUiState) = show { List(state) }

    @Composable
    private fun List(state: VoicePickUiState) {
        VoicePickContent(
            state,
            VoicePickActions(
                onOpenCharacterVoices = { calls += "setup" },
                onPick = { calls += it },
                onToggleSample = { calls += "sample $it" },
                onSave = { calls += "save" },
                onRetry = { calls += "retry" },
                onAnswers = { calls += "answers $it" }
            )
        )
    }

    @Test
    fun list_forACharacter_startsWithTheDefaultVoice() {
        showList(VoicePickUiState("Theo", list = VoiceList.Loaded(voices, selected = null, everyone = voices[1])))
        text(R.string.voice_pick_title, "Theo").assertIsDisplayed()
        text(R.string.voice_default_title).assertIsSelected().performClick()
        text(R.string.voice_name, 1).assertIsNotSelected().performClick()
        text(R.string.voice_save).performClick()
        assertEquals(listOf(null, "a", "save"), calls)
    }

    @Test
    fun list_answerSwitch_saysWhatItDoesAndCosts_andIsThereWithoutTheVoicesToo() {
        var state by mutableStateOf(
            VoicePickUiState("Theo", list = VoiceList.Loaded(voices, selected = null, everyone = voices[1]), answers = AnswerSwitchState(mayCharge = true))
        )
        show { List(state) }
        val cost = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.voice_answers_cost)
        composeRule.onNodeWithText(cost, substring = true).assertIsDisplayed()
        text(R.string.voice_answers).assertIsOff().performClick()
        assertEquals(listOf<Any?>("answers true"), calls)
        state = state.copy(answers = AnswerSwitchState(isOn = true, isSaving = true))
        text(R.string.voice_answers).assertIsOn().assertIsNotEnabled()
        composeRule.onNodeWithText(cost, substring = true).assertDoesNotExist()
        state = state.copy(service = VoiceService.Kokoro, list = VoiceList.Failed, answers = AnswerSwitchState(problem = VoicePickProblem.NotSaved))
        text(R.string.voice_answers).assertIsOff().assertIsEnabled()
        text(R.string.voice_save_failed).assertIsDisplayed()
    }

    @Test
    fun list_ofTheDefaultVoice_hasOnlyVoices() {
        showList(VoicePickUiState(list = VoiceList.Loaded(voices, selected = "b", everyone = voices[1])))
        // Only the title: there is no row of that name.
        text(R.string.voice_default_title).assertIsDisplayed()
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

    private fun failed(service: VoiceService, why: VoiceFailure, voiceId: String? = "a") = VoicePickUiState(
        characterName = "Theo",
        service = service,
        list = VoiceList.Loaded(voices, "a", voices[0]),
        sampleProblem = SampleProblem(voiceId, why, service)
    )

    @Test
    fun list_aSampleThatFailed_saysWhyUnderItsRow() {
        var state by mutableStateOf(failed(VoiceService.Kokoro, VoiceFailure.Unreached))
        show { List(state) }
        val eleven = string(R.string.voice_elevenlabs)
        val router = string(R.string.voice_openrouter)
        listOf(
            Triple(VoiceService.Kokoro, VoiceFailure.Unreached, string(R.string.voice_kokoro_unreached)),
            Triple(VoiceService.Kokoro, VoiceFailure.Refused, string(R.string.voice_kokoro_refused)),
            Triple(VoiceService.Other, VoiceFailure.Unreached, string(R.string.voice_other_unreached)),
            Triple(VoiceService.Other, VoiceFailure.NoKey, string(R.string.voice_other_needs_key)),
            Triple(VoiceService.Other, VoiceFailure.Refused, string(R.string.voice_other_refused)),
            Triple(VoiceService.OpenRouter, VoiceFailure.Unreached, string(R.string.voice_unreached, router)),
            Triple(VoiceService.OpenRouter, VoiceFailure.NoKey, string(R.string.voice_needs_key, router)),
            Triple(VoiceService.OpenRouter, VoiceFailure.Refused, string(R.string.voice_refused, router)),
            Triple(VoiceService.ElevenLabs, VoiceFailure.NoKey, string(R.string.voice_needs_key, eleven)),
            Triple(VoiceService.ElevenLabs, VoiceFailure.Refused, string(R.string.voice_refused, eleven))
        ).forEach { (service, why, expected) ->
            calls.clear()
            state = failed(service, why)
            composeRule.onNodeWithText(expected).assertIsDisplayed()
            text(R.string.voice_check_blocked).assertDoesNotExist()
            text(if (why == VoiceFailure.NoKey) R.string.voice_check_setup else R.string.voice_add_key).assertDoesNotExist()
            text(if (why == VoiceFailure.NoKey) R.string.voice_add_key else R.string.voice_check_setup).performClick()
            assertEquals(listOf<Any?>("setup"), calls)
        }
    }

    @Test
    fun list_aSamplesProblem_isBetweenItsRowAndTheNext_andIsReadAloud() {
        var state by mutableStateOf(failed(VoiceService.Kokoro, VoiceFailure.Unreached).copy(characterName = null))
        show { List(state) }
        val problem = composeRule.onNodeWithText(string(R.string.voice_kokoro_unreached), useUnmergedTree = true)
        fun top(text: String) = composeRule.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().top
        assertTrue(problem.getUnclippedBoundsInRoot().top > top("Voice 1") && problem.getUnclippedBoundsInRoot().top < top("Voice 2"))
        val line = composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)).assertIsDisplayed()
        val name = composeRule.onNodeWithText("Voice 1", useUnmergedTree = true)
        assertEquals("in line with the name", name.getUnclippedBoundsInRoot().left.value, line.getUnclippedBoundsInRoot().left.value, 1f)

        state = failed(VoiceService.Kokoro, VoiceFailure.Unreached, voiceId = null)
        assertTrue(problem.getUnclippedBoundsInRoot().top < top("Voice 2"))
        // Tried again: the spinner, and no problem.
        state = state.copy(sampleProblem = null, sample = VoiceSample("a"))
        problem.assertDoesNotExist()
        text(R.string.voice_check_setup).assertDoesNotExist()
    }

    @Test
    fun list_aBlockedAddress_andAFailureNobodyKnowsMoreAbout() {
        var state by mutableStateOf(failed(VoiceService.Kokoro, VoiceFailure.MaybeBlocked))
        show { List(state) }
        text(R.string.voice_kokoro_unreached).assertIsDisplayed()
        text(R.string.voice_check_blocked).assertIsDisplayed()
        text(R.string.voice_check_setup).assertIsDisplayed()
        for (service in listOf(VoiceService.Kokoro, VoiceService.ThisPhone)) {
            state = failed(service, VoiceFailure.Failed)
            text(R.string.voice_sample_failed).assertIsDisplayed()
            text(R.string.voice_check_setup).assertDoesNotExist()
            text(R.string.voice_add_key).assertDoesNotExist()
        }
    }

    private val saveOrFrom = SemanticsMatcher("Save or Voices from") { node ->
        val shown = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        string(R.string.voice_save) in shown || shown.any { it.startsWith("Voices from") }
    }

    private fun assertNotSetUp() {
        text(R.string.voice_none_yet).performScrollTo().assertIsDisplayed()
        text(R.string.voice_none_yet_detail).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(saveOrFrom, useUnmergedTree = true).assertCountEquals(0)
        text(R.string.voice_set_up_voices).performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf<Any?>("setup"), calls)
    }

    @Test
    fun list_withoutCharacterVoices_offersToSetThemUp_andThenHasTheVoices() {
        var state by mutableStateOf(VoicePickUiState("Theo", service = VoiceService.None, list = VoiceList.Loaded(voices, null, voices[0])))
        show { List(state) }
        text(R.string.voice_pick_title, "Theo").assertIsDisplayed()
        text(R.string.voice_name, 2).assertDoesNotExist()
        assertNotSetUp()
        state = state.copy(service = VoiceService.Kokoro)
        text(R.string.voice_none_yet).assertDoesNotExist()
        text(R.string.voice_name, 2).assertIsDisplayed()
        text(R.string.voice_save).assertIsDisplayed()
    }

    @Test
    fun list_withTheLargestFont_settingUpCanBeReached() {
        show {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                List(VoicePickUiState("Theo", service = VoiceService.None))
            }
        }
        assertNotSetUp()
    }

    @Test
    fun list_theSoundIsTakenOrOff_isSaidWithoutAButton() {
        var state by mutableStateOf(failed(VoiceService.Kokoro, VoiceFailure.SoundTaken))
        show { List(state) }
        for (service in listOf(VoiceService.Kokoro, VoiceService.ThisPhone)) {
            for ((why, line) in listOf(VoiceFailure.SoundTaken to R.string.voice_sound_taken, VoiceFailure.VolumeOff to R.string.voice_volume_off)) {
                state = failed(service, why)
                text(line).assertIsDisplayed()
                text(R.string.voice_check_setup).assertDoesNotExist()
                text(R.string.voice_add_key).assertDoesNotExist()
            }
        }
        // It plays all the same.
        state = state.copy(sample = VoiceSample("a", isPlaying = true))
        text(R.string.voice_volume_off).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.voice_stop_sample, "Voice 1")).assertIsDisplayed()
    }

    @Test
    fun list_aLongWait_isSaidUnderTheRow_andTheButtonStaysStop() {
        fun waiting(service: VoiceService) =
            failed(service, VoiceFailure.Failed).copy(sampleProblem = null, sample = VoiceSample("a", waitingFor = service))
        var state by mutableStateOf(waiting(VoiceService.Kokoro))
        show { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) { List(state) } }
        for ((service, line) in listOf(
            VoiceService.Kokoro to string(R.string.voice_waiting_kokoro),
            VoiceService.OpenRouter to string(R.string.voice_waiting, string(R.string.voice_openrouter)),
            VoiceService.ElevenLabs to string(R.string.voice_waiting, string(R.string.voice_elevenlabs)),
            VoiceService.Other to string(R.string.voice_waiting_other)
        )) {
            state = waiting(service)
            composeRule.onNodeWithText(line).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithContentDescription(string(R.string.voice_stop_sample, "Voice 1")).assertExists()
            text(R.string.voice_check_setup).assertDoesNotExist()
        }
        state = state.copy(sample = VoiceSample("a", isPlaying = true))
        text(R.string.voice_waiting_other).assertDoesNotExist()
    }

    @Test
    fun list_saysWhoseVoicesTheseAre() {
        var state by mutableStateOf(VoicePickUiState(list = VoiceList.Loaded(voices, "a", voices[0])))
        show { List(state) }
        composeRule.onNodeWithContentDescription(string(R.string.voice_from_change_spoken)).assertDoesNotExist()
        for ((service, expected) in listOf(
            VoiceService.Kokoro to string(R.string.voice_from, string(R.string.voice_kokoro)),
            VoiceService.ThisPhone to string(R.string.voice_from_phone),
            VoiceService.Other to string(R.string.voice_from_other)
        )) {
            for (list in listOf(VoiceList.Loaded(voices, "a", voices[0]), VoiceList.Loading, VoiceList.Failed)) {
                state = VoicePickUiState(service = service, list = list)
                composeRule.onNodeWithText(expected).assertIsDisplayed()
            }
        }
        composeRule.onNodeWithContentDescription(string(R.string.voice_from_change_spoken)).performClick()
        assertEquals(listOf<Any?>("setup"), calls)
    }

    @Test
    fun list_withoutAKey_offersToAddOne() {
        showList(VoicePickUiState(service = VoiceService.ElevenLabs, list = VoiceList.NoKey))
        text(R.string.voice_needs_key, string(R.string.voice_elevenlabs)).assertIsDisplayed()
        text(R.string.voice_load_failed).assertDoesNotExist()
        text(R.string.voice_retry).assertDoesNotExist()
        text(R.string.voice_add_key).performClick()
        assertEquals(listOf<Any?>("setup"), calls)
    }

    @Test
    fun list_withTheLargestFont_aProblemCanBeReached() {
        show {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) { List(failed(VoiceService.Kokoro, VoiceFailure.MaybeBlocked)) }
        }
        text(R.string.voice_check_setup).performScrollTo().assertIsDisplayed().performClick()
        text(R.string.voice_save).assertIsDisplayed()
        assertEquals(listOf<Any?>("setup"), calls)
    }

    @Test
    fun service_notConnectedYet_saysWhatStaysInUse() {
        var state by mutableStateOf(CharacterVoicesUiState.Content(VoiceSource.Service, VoiceService.Kokoro, service = VoiceServiceState(VoiceService.ElevenLabs)))
        show { CharacterVoicesContent(state, keyField, CharacterVoicesActions()) }
        val kokoro = string(R.string.voice_kokoro)
        val eleven = string(R.string.voice_elevenlabs)
        text(R.string.voice_stays, kokoro, eleven).assertIsDisplayed()
        state = state.copy(saved = VoiceService.ThisPhone)
        text(R.string.voice_stays_phone, eleven).assertIsDisplayed()
        state = state.copy(saved = VoiceService.Other)
        text(R.string.voice_stays_other, eleven).assertIsDisplayed()
        state = state.copy(saved = VoiceService.Kokoro, service = VoiceServiceState(VoiceService.Other))
        text(R.string.voice_stays, kokoro, string(R.string.voice_stays_until_other)).assertIsDisplayed()
        for (none in listOf(state.copy(saved = VoiceService.None), state.copy(saved = VoiceService.Other), state.copy(service = VoiceServiceState()))) {
            state = none
            composeRule.onNodeWithText("in use until", substring = true).assertDoesNotExist()
        }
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
