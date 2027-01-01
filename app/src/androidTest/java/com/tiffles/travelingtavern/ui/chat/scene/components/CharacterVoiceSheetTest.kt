package com.tiffles.travelingtavern.ui.chat.scene.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.chat.scene.VoiceSheetUse
import com.tiffles.travelingtavern.ui.settings.voice.SampleProblem
import com.tiffles.travelingtavern.ui.settings.voice.VoiceList
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickActions
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickProblem
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CharacterVoiceSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<Any?>()
    private val voices = listOf("Sarah", "Brian", "Charlie", "George", "Liam", "Will", "Ada", "Mae").mapIndexed { i, name -> Voice(name, i + 1, "American", name) }

    private fun show(state: VoicePickUiState, use: VoiceSheetUse = VoiceSheetUse.GetVoiceNote, fontScale: Float = 1f) = composeRule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { TravelingTavernTheme {
            Box(Modifier.testTag(SHEET).requiredHeight(400.dp)) {
                CharacterVoiceSheetContent(
                    use,
                    state.copy(characterName = "Theo"),
                    VoicePickActions(
                        onPick = { calls += it },
                        onToggleSample = { calls += "play $it" },
                        onSave = { calls += "save" },
                        onRetry = { calls += "retry" },
                        onOpenCharacterVoices = { calls += "setup" }
                    )
                )
            }
        } }
    }

    private companion object {
        const val SHEET = "sheet"
    }

    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(context.getString(id, *args))

    @Test
    fun theDefaultVoiceIsFirst_andTheButtonStaysInViewUnderALongList() {
        show(VoicePickUiState(list = VoiceList.Loaded(voices, selected = null, everyone = voices[0])))
        text(R.string.voice_pick_title, "Theo").assertIsDisplayed()
        text(R.string.voice_pick_intro).assertIsDisplayed()
        text(R.string.voice_default_title).assertIsSelected()
        composeRule.onNodeWithContentDescription(context.getString(R.string.voice_play_sample, context.getString(R.string.voice_default_title))).performClick()
        composeRule.onNodeWithText("Brian").assertIsNotSelected().performClick()
        text(R.string.scene_voice_get).assertIsDisplayed().performClick()
        assertEquals(listOf<Any?>("play null", "Brian", "save"), calls)
    }

    @Test
    fun changingAVoice_onlySaves_andSaysWhenThatFailed() {
        val list = VoiceList.Loaded(voices, selected = "Brian", everyone = voices[0])
        show(VoicePickUiState(list = list, problem = VoicePickProblem.NotSaved), VoiceSheetUse.Change)
        text(R.string.voice_save_failed).assertIsDisplayed()
        text(R.string.scene_voice_get).assertDoesNotExist()
        text(R.string.voice_save).assertIsEnabled()
    }

    @Test
    fun withoutTheVoices_theDefaultVoiceCanStillBeUsed() {
        show(VoicePickUiState(list = VoiceList.Failed, isDefaultPicked = true))
        text(R.string.voice_load_failed).assertIsDisplayed()
        text(R.string.voice_default_title).assertIsSelected()
        text(R.string.voice_retry).performClick()
        text(R.string.scene_voice_get).assertIsEnabled().performClick()
        assertEquals(listOf<Any?>("retry", "save"), calls)
    }

    @Test
    fun withoutAKey_theDefaultVoiceStays_andTheKeyCanBeAdded() {
        show(VoicePickUiState(service = VoiceService.ElevenLabs, list = VoiceList.NoKey, isDefaultPicked = true))
        text(R.string.voice_from, context.getString(R.string.voice_elevenlabs)).assertIsDisplayed()
        text(R.string.voice_needs_key, context.getString(R.string.voice_elevenlabs)).assertIsDisplayed()
        text(R.string.voice_retry).assertDoesNotExist()
        text(R.string.voice_default_title).assertIsSelected()
        text(R.string.voice_add_key).performClick()
        text(R.string.scene_voice_get).assertIsEnabled().performClick()
        assertEquals(listOf<Any?>("setup", "save"), calls)
    }

    @Test
    fun aSampleThatFailed_saysWhyUnderItsRow_andChangeOpensTheSetup() {
        val list = VoiceList.Loaded(voices, selected = null, everyone = voices[0])
        show(VoicePickUiState(service = VoiceService.Kokoro, list = list, sampleProblem = SampleProblem("Sarah", VoiceFailure.Unreached, VoiceService.Kokoro)))
        composeRule.onNodeWithContentDescription(context.getString(R.string.voice_from_change_spoken)).performClick()
        text(R.string.voice_kokoro_unreached).assertIsDisplayed()
        text(R.string.voice_check_setup).performScrollTo().performClick()
        text(R.string.scene_voice_get).assertIsDisplayed()
        assertEquals(listOf<Any?>("setup", "setup"), calls)
    }

    @Test
    fun withTheLargestFont_aProblemCanBeReached() {
        val list = VoiceList.Loaded(voices, selected = null, everyone = voices[0])
        show(
            VoicePickUiState(service = VoiceService.Kokoro, list = list, sampleProblem = SampleProblem(null, VoiceFailure.Unreached, VoiceService.Kokoro)),
            fontScale = 2f
        )
        text(R.string.voice_check_setup).performScrollTo().assertIsDisplayed().performClick()
        text(R.string.scene_voice_get).assertIsDisplayed()
        assertEquals(listOf<Any?>("setup"), calls)
    }

    @Test
    fun whileLoading_theButtonWaits() {
        show(VoicePickUiState(isDefaultPicked = true))
        text(R.string.scene_voice_get).assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun whileSaving_theButtonCannotBeTappedAgain() {
        show(VoicePickUiState(list = VoiceList.Loaded(voices, selected = "Brian", everyone = voices[0]), isSaving = true))
        composeRule.onNodeWithTag(SHEET).assertIsDisplayed()
        composeRule.onAllNodes(hasClickAction() and isEnabled() and hasText(context.getString(R.string.scene_voice_get))).assertCountEquals(0)
    }

    @Test
    fun withTheLargestFont_theButtonStaysInView() {
        show(VoicePickUiState(list = VoiceList.Loaded(voices, selected = null, everyone = voices[0])), fontScale = 2f)
        text(R.string.scene_voice_get).assertIsDisplayed().performClick()
        assertEquals(listOf<Any?>("save"), calls)
    }
}
