package com.tiffles.travelingtavern.ui.chat.voice.components

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteChange
import com.tiffles.travelingtavern.ui.chat.voice.FixVoiceNoteUiState.FixingText
import com.tiffles.travelingtavern.ui.chat.voice.FixVoiceNoteUiState.RecordingAgain
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The sheet of Fix the text and the question of Record again. */
@RunWith(AndroidJUnit4::class)
class FixVoiceNoteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any>()
    private val note = OwnVoiceNote(ChatRef("Theo.png", "Theo - 1"), 3, "today", "I made it comb.", isLatest = true, replyBy = "Theo")
    private var state by mutableStateOf(FixingText(note))

    private fun text(@StringRes id: Int, vararg args: Any) =
        composeRule.onNodeWithText(InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args))

    private fun showSheet(first: FixingText) {
        state = first
        composeRule.setContent {
            TravelingTavernTheme { FixTextContent(state, onTextChange = { state = state.copy(text = it) }, onSave = { calls += it }) }
        }
    }

    @Test
    fun theLatest_offersBoth_onceTheTextIsAnotherOne() {
        showSheet(FixingText(note))
        text(R.string.voice_fix_detail).assertIsDisplayed()
        text(R.string.voice_fix_new_reply).assertIsNotEnabled()
        text(R.string.voice_fix_only_save).assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("I made it home.")
        text(R.string.voice_fix_new_reply).assertIsEnabled().performClick()
        text(R.string.voice_fix_only_save).assertIsEnabled().performClick()
        assertEquals(listOf<Any>(true, false), calls)
        composeRule.onNode(hasSetTextAction()).performTextReplacement(" ")
        text(R.string.voice_fix_new_reply).assertIsNotEnabled()
        text(R.string.voice_fix_only_save).assertIsNotEnabled()
    }

    @Test
    fun anOlderOne_canOnlyBeSaved() {
        showSheet(FixingText(note.copy(isLatest = false), "I made it home."))
        text(R.string.voice_fix_new_reply).assertDoesNotExist()
        text(R.string.voice_fix_only_save).assertIsEnabled().performClick()
        assertEquals(listOf<Any>(false), calls)
    }

    @Test
    fun saving_waits() {
        showSheet(FixingText(note, "I made it home.", isSaving = true))
        text(R.string.voice_fix_new_reply).assertIsNotEnabled()
        text(R.string.voice_fix_only_save).assertIsNotEnabled()
    }

    @Test
    fun notSaved_saysWhy_andCanBeTriedAgain() {
        showSheet(FixingText(note, "I made it home.", problem = OwnVoiceNoteChange.Failed))
        text(R.string.app_prompt_save_failed).assertIsDisplayed()
        text(R.string.voice_fix_new_reply).assertIsEnabled()
    }

    private fun showQuestion(state: RecordingAgain) = composeRule.setContent {
        TravelingTavernTheme { RecordAgainDialog(state, onConfirm = { calls += "delete" }, onDismiss = { calls += "cancel" }) }
    }

    @Test
    fun recordAgain_namesTheReplyThatGoes() {
        showQuestion(RecordingAgain(note))
        text(R.string.voice_again_question).assertIsDisplayed()
        text(R.string.voice_again_detail_reply, "Theo").assertIsDisplayed()
        text(R.string.voice_again_confirm).performClick()
        text(R.string.lorebook_cancel).performClick()
        assertEquals(listOf<Any>("delete", "cancel"), calls)
    }

    @Test
    fun recordAgain_withoutAReply_namesOnlyTheVoiceNote() {
        showQuestion(RecordingAgain(note.copy(replyBy = null)))
        text(R.string.voice_again_detail).assertIsDisplayed()
    }

    @Test
    fun recordAgain_deleting_waits() {
        showQuestion(RecordingAgain(note, isDeleting = true))
        text(R.string.voice_again_confirm).assertIsNotEnabled()
        text(R.string.lorebook_cancel).assertIsNotEnabled()
    }
}
