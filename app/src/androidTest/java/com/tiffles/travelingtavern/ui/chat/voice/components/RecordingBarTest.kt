package com.tiffles.travelingtavern.ui.chat.voice.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.VoiceRecording
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteProblem
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class RecordingBarTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()
    private val recording = VoiceRecording("a", 65.6.seconds, List(25) { it * 4 })

    private fun show(state: VoiceNoteUiState, fontScale: Float = 1f) = composeRule.setContent {
        TravelingTavernTheme {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                RecordingBar(
                    state, onDiscard = { calls += "discard" }, onSend = { calls += "send" }, onTogglePlay = { calls += "play" },
                    onOpenVoiceSettings = { calls += "settings" },
                    modifier = Modifier.width(344.dp)
                )
            }
        }
    }

    private fun button(@StringRes name: Int) = composeRule.onNodeWithContentDescription(context.getString(name))
    private fun text(@StringRes text: Int) = composeRule.onNodeWithText(context.getString(text))

    @Test
    fun recording_showsTheTime_andSendsOrThrowsAway() {
        show(VoiceNoteUiState.Recording(6.9.seconds, listOf(10, 90)))
        composeRule.onNodeWithText("0:06").assertIsDisplayed()
        button(R.string.own_voice_send).performClick()
        button(R.string.own_voice_throw_away).performClick()
        button(R.string.own_voice_play).assertDoesNotExist()
        assertEquals(listOf("send", "discard"), calls)
    }

    @Test
    fun kept_playsAndWaitsForSend() {
        show(VoiceNoteUiState.Kept(recording))
        composeRule.onNodeWithText("1:06").assertIsDisplayed()
        button(R.string.own_voice_play).performClick()
        button(R.string.own_voice_send).performClick()
        text(R.string.own_voice_try_again).assertDoesNotExist()
        assertEquals(listOf("play", "send"), calls)
    }

    @Test
    fun playing_offersStop() {
        show(VoiceNoteUiState.Kept(recording, isPlaying = true))
        button(R.string.own_voice_stop_playing).performClick()
        assertEquals(listOf("play"), calls)
    }

    @Test
    fun sending_canOnlyBeCalledOff() {
        show(VoiceNoteUiState.Sending(recording))
        text(R.string.own_voice_sending).assertIsDisplayed()
        button(R.string.own_voice_send).assertDoesNotExist()
        button(R.string.own_voice_cancel).performClick()
        assertEquals(listOf("discard"), calls)
    }

    @Test
    fun noWords_saysSoWithTryAgain() = problem(VoiceNoteProblem.NoWords, R.string.own_voice_no_words)

    @Test
    fun notHeard_saysSoWithTryAgain() = problem(VoiceNoteProblem.NotHeard, R.string.own_voice_not_heard)

    @Test
    fun aChatThatDidNotLoad_saysSoWithTryAgain() = problem(VoiceNoteProblem.ChatNotLoaded, R.string.chat_send_not_loaded)

    @Test
    fun aPhoneThatCannotHear_saysSoWithTryAgain() = problem(VoiceNoteProblem.CannotHear, R.string.own_voice_cannot_hear)

    @Test
    fun aPhoneThatCannotHear_offersTheVoiceSettings_alsoAtTheLargestFont() {
        show(VoiceNoteUiState.Kept(recording, VoiceNoteProblem.CannotHear), fontScale = 2f)
        text(R.string.own_voice_open_settings).assertIsDisplayed().performClick()
        assertEquals(listOf("settings"), calls)
    }

    @Test
    fun notSent_saysSoWithTryAgain_alsoAtTheLargestFont() = problem(VoiceNoteProblem.NotSent, R.string.own_voice_not_sent, fontScale = 2f)

    private fun problem(problem: VoiceNoteProblem, @StringRes message: Int, fontScale: Float = 1f) {
        show(VoiceNoteUiState.Kept(recording, problem), fontScale)
        text(message).assertIsDisplayed()
        button(R.string.own_voice_play).assertIsDisplayed()
        button(R.string.own_voice_send).assertDoesNotExist()
        if (problem != VoiceNoteProblem.CannotHear) text(R.string.own_voice_open_settings).assertDoesNotExist()
        text(R.string.own_voice_try_again).assertIsDisplayed().performClick()
        assertEquals(listOf("send"), calls)
    }
}
