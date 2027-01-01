package com.tiffles.travelingtavern.ui.chat.components

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.characters.pictures.CharacterPicturesUiState
import com.tiffles.travelingtavern.ui.chat.scene.CharacterVoice
import com.tiffles.travelingtavern.ui.settings.voice.AnswerSwitchState
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CharacterSwitchContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val actions = CharacterSwitchActions(
        onAutoVoice = { calls += "voice $it" },
        onOpenVoices = { calls += "voices" },
        onSetUpVoices = { calls += "set up voices" },
        onAutoPictures = { calls += "pictures $it" },
        onSetUpPictures = { calls += "set up pictures" }
    )

    private fun string(@StringRes id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun show(switch: CharacterSwitch, state: CharacterSwitchState) =
        composeRule.setContent { TravelingTavernTheme { CharacterSwitchContent(switch, state, actions) } }

    @Test
    fun autoVoice_hasTheSwitchAndTheVoice() {
        val voiceNotes = VoicePickUiState("Bob", VoiceService.ElevenLabs, answers = AnswerSwitchState(mayCharge = true))
        show(CharacterSwitch.AutoVoice, CharacterSwitchState(voiceNotes, CharacterVoice.Default))
        composeRule.onNodeWithText(string(R.string.voice_answers_cost), substring = true).assertExists()
        composeRule.onNodeWithText(string(R.string.voice_answers)).assertIsOff().performClick()
        composeRule.onNodeWithText(string(R.string.voice_default_title)).performClick()
        assertEquals(listOf("voice true", "voices"), calls)
    }

    @Test
    fun autoPictures_hasTheSwitch() {
        val pictures = CharacterPicturesUiState("Bob", isLoading = false, isSetUp = true, sendsWhenAsked = true)
        show(CharacterSwitch.AutoPictures, CharacterSwitchState(pictures = pictures))
        composeRule.onNodeWithText(string(R.string.character_pictures_send)).assertIsOn().performClick()
        assertEquals(listOf("pictures false"), calls)
    }

    @Test
    fun withoutVoices_itLeadsToSettingThemUp() {
        show(CharacterSwitch.AutoVoice, CharacterSwitchState(VoicePickUiState("Bob", VoiceService.None)))
        composeRule.onNodeWithText(string(R.string.voice_answers)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.voice_set_up_voices)).performClick()
        assertEquals(listOf("set up voices"), calls)
    }

    @Test
    fun withoutAPictureProfile_itLeadsToSettingOneUp() {
        // A switch that was on before the last profile was deleted.
        show(CharacterSwitch.AutoPictures, CharacterSwitchState(pictures = CharacterPicturesUiState("Bob", isLoading = false, sendsWhenAsked = true)))
        composeRule.onNodeWithText(string(R.string.character_pictures_send)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.make_picture_set_up)).performClick()
        assertEquals(listOf("set up pictures"), calls)
    }
}
