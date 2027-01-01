package com.tiffles.travelingtavern.ui.chat.voice.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.VoiceRecording
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteProblem
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    private val actions = VoiceNoteActions(
        onStart = { calls += "start" }, onStop = { calls += "stop" }, onDiscard = { calls += "discard" }, onRecordAgain = { calls += "again" },
        onSend = { calls += "send" }, onTryAgain = { calls += "retry" }, onTogglePlay = { calls += "play" }, onToggleWords = { calls += "words" },
        onFixWords = { calls += "fix" }, onOpenVoiceSettings = { calls += "settings" }
    )

    private fun show(state: VoiceNoteUiState, fontScale: Float = 1f, width: Dp = 344.dp) = composeRule.setContent {
        TravelingTavernTheme {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                RecordingBar(state, characterName = "Theo", actions = actions, modifier = Modifier.width(width))
            }
        }
    }

    private fun button(@StringRes name: Int) = composeRule.onNodeWithContentDescription(context.getString(name))
    private fun text(@StringRes text: Int) = composeRule.onNodeWithText(context.getString(text))

    @Test
    fun recording_stopsOrThrowsAway_andNeverSends() {
        show(VoiceNoteUiState.Recording(6.9.seconds, listOf(10, 90)))
        composeRule.onNodeWithText("0:06").assertIsDisplayed()
        button(R.string.own_voice_stop).performClick()
        button(R.string.own_voice_throw_away).performClick()
        listOf(R.string.own_voice_send, R.string.own_voice_play, R.string.own_voice_again, R.string.own_voice_show_text)
            .forEach { button(it).assertDoesNotExist() }
        assertEquals(listOf("stop", "discard"), calls)
    }

    @Test
    fun kept_everyButtonDoesItsOwn_andTheWordsAreHidden() {
        show(VoiceNoteUiState.Kept(recording, words = WORDS))
        composeRule.onNodeWithText("1:06").assertIsDisplayed()
        composeRule.onNodeWithText(WORDS).assertDoesNotExist()
        button(R.string.own_voice_play).performClick()
        button(R.string.own_voice_show_text).performClick()
        button(R.string.own_voice_throw_away).performClick()
        button(R.string.own_voice_again).performClick()
        button(R.string.own_voice_send).performClick()
        text(R.string.own_voice_try_again).assertDoesNotExist()
        assertEquals(listOf("play", "words", "discard", "again", "send"), calls)
    }

    @Test
    fun playing_offersPause() {
        show(VoiceNoteUiState.Kept(recording, isPlaying = true, played = 20.seconds))
        button(R.string.own_voice_pause).performClick()
        assertEquals(listOf("play"), calls)
    }

    @Test
    fun opened_theWordsAreMade_andSendStillWorks() {
        show(VoiceNoteUiState.Kept(recording, showsWords = true))
        text(R.string.own_voice_making_text).assertIsDisplayed()
        text(R.string.voice_fix_title).assertDoesNotExist()
        button(R.string.own_voice_hide_text).performClick()
        button(R.string.own_voice_send).performClick()
        assertEquals(listOf("words", "send"), calls)
    }

    @Test
    fun opened_showsTheWords_withFixTheText() {
        show(VoiceNoteUiState.Kept(recording, words = WORDS, showsWords = true))
        composeRule.onNodeWithText(context.getString(R.string.own_voice_will_read, "Theo")).assertIsDisplayed()
        composeRule.onNodeWithText(WORDS).assertIsDisplayed()
        text(R.string.voice_fix_title).assertIsDisplayed().performClick()
        assertEquals(listOf("fix"), calls)
    }

    @Test
    fun manyWords_scroll_andLeaveTheButtonsOnTheScreen() {
        val lines = List(20) { "Line $it" }.joinToString("\n")
        show(VoiceNoteUiState.Kept(recording, words = lines, showsWords = true), fontScale = 2f)
        val words = composeRule.onNodeWithText(lines).assertIsDisplayed()
        words.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        text(R.string.voice_fix_title).assertIsDisplayed()
        button(R.string.own_voice_send).assertIsDisplayed()
    }

    @Test
    fun recordAgain_keepsItsWholeLabel_alsoOnANarrowScreenAtTheLargestFont() {
        show(VoiceNoteUiState.Kept(recording), fontScale = 2f, width = 304.dp)
        theButtonsFit(button(R.string.own_voice_send), 304.dp)
    }

    @Test
    fun recordAgain_fitsBesideTryAgain_alsoOnANarrowScreenAtTheLargestFont() {
        show(VoiceNoteUiState.Kept(recording, VoiceNoteProblem.NoWords), fontScale = 2f, width = 304.dp)
        theButtonsFit(text(R.string.own_voice_try_again), 304.dp)
    }

    private fun theButtonsFit(last: SemanticsNodeInteraction, width: Dp) {
        val trash = button(R.string.own_voice_throw_away).assertIsDisplayed().getUnclippedBoundsInRoot()
        val again = button(R.string.own_voice_again).assertIsDisplayed().getUnclippedBoundsInRoot()
        val end = last.assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("beside the trash can: $trash $again", trash.right <= again.left)
        assertTrue("whole: $again", again.right <= width && again.right - again.left > 170.dp)
        assertTrue("on the screen, at its end: $end", end.right <= width && end.right >= width - 12.dp)
        assertTrue("not over each other: $again $end", again.right <= end.left || again.bottom <= end.top)
    }

    @Test
    fun sending_canOnlyBeCalledOff() {
        show(VoiceNoteUiState.Sending(recording))
        text(R.string.own_voice_sending).assertIsDisplayed()
        listOf(R.string.own_voice_send, R.string.own_voice_again, R.string.own_voice_throw_away).forEach { button(it).assertDoesNotExist() }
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
    fun aChatThatIsLoading_saysSoWithTryAgain() = problem(VoiceNoteProblem.ChatLoading, R.string.chat_send_loading)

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
        listOf(R.string.own_voice_play, R.string.own_voice_throw_away, R.string.own_voice_again).forEach { button(it).assertIsDisplayed() }
        listOf(R.string.own_voice_send, R.string.own_voice_show_text).forEach { button(it).assertDoesNotExist() }
        if (problem != VoiceNoteProblem.CannotHear) text(R.string.own_voice_open_settings).assertDoesNotExist()
        text(R.string.own_voice_try_again).assertIsDisplayed().performClick()
        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun theSheet_savesOnlyWhatChanged() {
        composeRule.setContent {
            TravelingTavernTheme {
                var text by remember { mutableStateOf(WORDS) }
                FixRecordedTextContent(text, canSave = text != WORDS, characterName = "Theo", onTextChange = { text = it }, onSave = { calls += text })
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.own_voice_fix_detail, "Theo")).assertIsDisplayed()
        text(R.string.own_voice_fix_save).assertIsNotEnabled()
        text(R.string.voice_fix_new_reply).assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("I made it.")
        text(R.string.own_voice_fix_save).assertIsEnabled().performClick()
        assertEquals(listOf("I made it."), calls)
    }

    private companion object {
        const val WORDS = "I made it home."
    }
}
