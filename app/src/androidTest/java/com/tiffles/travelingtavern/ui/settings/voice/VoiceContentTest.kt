package com.tiffles.travelingtavern.ui.settings.voice

import androidx.compose.runtime.Composable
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
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoice
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The three Voice pages: Voice, Character voices, and the list of voices. */
@RunWith(AndroidJUnit4::class)
class VoiceContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any?>()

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
        showVoice(VoiceSettingsUiState.Content(VoiceService.ThisPhone, everyone = 2))
        text(R.string.voice_this_phone).assertIsDisplayed()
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

    // Character voices

    private fun showCharacterVoices(state: CharacterVoicesUiState) = show {
        CharacterVoicesContent(
            state,
            CharacterVoicesActions(
                onShow = { calls += it },
                onUseThisPhone = { calls += "use" },
                onRetryVoices = { calls += "retry" }
            )
        )
    }

    @Test
    fun characterVoices_none_hasNoButton() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceService.None, VoiceService.None, PhoneVoicesState.Ready))
        text(R.string.voice_none).assertIsSelected()
        text(R.string.voice_use_this_phone).assertDoesNotExist()
        text(R.string.voice_this_phone).assertIsNotSelected().performClick()
        assertEquals(listOf<Any?>(VoiceService.ThisPhone), calls)
    }

    @Test
    fun characterVoices_thisPhone_waitsForItsButton() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceService.ThisPhone, VoiceService.None, PhoneVoicesState.Ready))
        text(R.string.voice_phone_detail).assertIsDisplayed()
        text(R.string.voice_phone_other_phones).assertIsDisplayed()
        text(R.string.voice_use_this_phone).assertIsEnabled().performClick()
        assertEquals(listOf<Any?>("use"), calls)
    }

    @Test
    fun characterVoices_inUse_hasNothingLeftToTap() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceService.ThisPhone, VoiceService.ThisPhone, PhoneVoicesState.Ready))
        text(R.string.voice_this_phone).assertIsSelected()
        text(R.string.voice_use_this_phone).assertDoesNotExist()
    }

    @Test
    fun characterVoices_saving_andNotSaved() {
        showCharacterVoices(
            CharacterVoicesUiState.Content(
                VoiceService.ThisPhone, VoiceService.None, PhoneVoicesState.Ready, isSaving = true, problem = VoiceSaveProblem.Failed
            )
        )
        text(R.string.voice_save_failed).assertIsDisplayed()
        text(R.string.voice_use_this_phone).assertIsNotEnabled()
        text(R.string.voice_none).assertIsNotEnabled()
    }

    @Test
    fun characterVoices_aPhoneWithoutVoices_pointsToItsSettings() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceService.ThisPhone, VoiceService.None, PhoneVoicesState.None))
        text(R.string.voice_phone_none).assertIsDisplayed()
        text(R.string.voice_phone_settings).assertIsDisplayed()
        text(R.string.voice_use_this_phone).assertDoesNotExist()
    }

    @Test
    fun characterVoices_notLoaded_canBeTriedAgain() {
        showCharacterVoices(CharacterVoicesUiState.Content(VoiceService.ThisPhone, VoiceService.None, PhoneVoicesState.Failed))
        text(R.string.voice_load_failed).assertIsDisplayed()
        text(R.string.voice_retry).performClick()
        assertEquals(listOf<Any?>("retry"), calls)
    }

    // The list of voices

    private val voices = listOf(PhoneVoice("a", 1, "English (US)"), PhoneVoice("b", 2, "English (UK)"))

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
