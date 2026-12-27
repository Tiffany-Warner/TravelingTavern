package com.tiffles.travelingtavern.ui.chat.prompts.editor

import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.ui.chat.prompts.previewAppPrompts
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppPromptEditorContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any>()

    private fun text(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private fun node(id: Int) = composeRule.onNodeWithText(text(id))

    private fun editing(kind: AppPromptKind) =
        AppPromptEditorContentState.Editing(previewAppPrompts(kind.set).first { it.kind == kind })

    private fun show(kind: AppPromptKind, content: AppPromptEditorContentState = editing(kind), showDiscard: Boolean = false) =
        composeRule.setContent {
            TravelingTavernTheme {
                AppPromptEditorContent(
                    AppPromptEditorUiState(kind, content, showDiscard),
                    AppPromptEditorActions(
                        onBack = { calls += "back" },
                        onRetry = { calls += "retry" },
                        onText = { calls += it },
                        onHowOften = { calls += it },
                        onSave = { calls += "save" },
                        onAskReset = { calls += "ask reset" },
                        onReset = { calls += "reset" },
                        onCancelReset = { calls += "cancel reset" },
                        onDiscard = { calls += "discard" },
                        onKeepEditing = { calls += "keep" }
                    )
                )
            }
        }

    @Test
    fun mindRead_hasItsLinesAndHowOften_andSaveWaitsForAChange() {
        show(AppPromptKind.MindRead)
        node(R.string.scene_mind_read).assertIsDisplayed()
        node(R.string.mb_prompt_save).assertIsNotEnabled()
        node(R.string.app_prompt_names).performScrollTo().assertIsDisplayed()
        node(R.string.scene_prompt_bubble).performScrollTo().assertIsDisplayed()
        node(R.string.scene_prompt_every_other).performScrollTo().assertIsSelected()
        node(R.string.scene_prompt_every_reply).assertIsNotSelected().performClick()
        node(R.string.scene_prompt_every_third).assertIsNotSelected().performClick()
        assertEquals(listOf<Any>(HowOften.EveryReply, HowOften.EveryThird), calls)
    }

    @Test
    fun anAction_hasNoHowOften_andAChangeCanBeSaved() {
        val state = editing(AppPromptKind.StirThingsUp)
        show(AppPromptKind.StirThingsUp, state.copy(text = "Something new"))
        node(R.string.app_prompt_names).performScrollTo().assertIsDisplayed()
        node(R.string.scene_prompt_bubble).assertDoesNotExist()
        node(R.string.scene_prompt_how_often).assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Rain")
        waitForKeyboard()
        node(R.string.mb_prompt_save).assertIsEnabled().performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("Rain", "save"), calls) }
    }

    @Test
    fun voiceNote_hasOnlyThePrompt_andItsInfo() {
        show(AppPromptKind.VoiceNote)
        node(R.string.voice_note_prompt).assertIsDisplayed()
        node(R.string.app_prompt_names).performScrollTo().assertIsDisplayed()
        node(R.string.scene_prompt_bubble).assertDoesNotExist()
        node(R.string.scene_prompt_how_often).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(text(R.string.app_prompt_info_title)).performClick()
        listOf(R.string.voice_note_info_what, R.string.voice_note_info_own_line, R.string.voice_note_info_once, R.string.scene_info_note).forEach { node(it).assertExists() }
    }

    @Test
    fun tone_hasItsOwnInfo() {
        show(AppPromptKind.Tone)
        node(R.string.voice_tone_prompt).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.app_prompt_info_title)).performClick()
        listOf(R.string.voice_tone_info_what, R.string.voice_tone_info_gone, R.string.scene_info_note).forEach { node(it).assertExists() }
    }

    @Test
    fun aPicturePrompt_hasChipsThatPutTheirWordInTheText() {
        show(AppPromptKind.ScenePicture, editing(AppPromptKind.ScenePicture).copy(text = ""))
        node(R.string.scene_prompt_how_often).assertDoesNotExist()
        node(R.string.picture_prompt_add_moment).performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("{{moment}}"), calls) }
    }

    @Test
    fun theSelfiePromptsInfo() {
        show(AppPromptKind.Selfie)
        node(R.string.picture_prompt_add_looks).assertExists()
        openInfo()
        listOf(R.string.picture_prompt_info_service, R.string.picture_prompt_info_words).forEach { node(it).assertExists() }
    }

    @Test
    fun theMomentsPrompt_hasNoChips_andItsOwnInfo() {
        show(AppPromptKind.Moment)
        node(R.string.picture_prompt_add_looks).assertDoesNotExist()
        openInfo()
        node(R.string.picture_prompt_info_moment).assertExists()
        node(R.string.picture_prompt_info_service).assertDoesNotExist()
    }

    @Test
    fun reset_isOffForAnOriginal() {
        show(AppPromptKind.MindRead)
        composeRule.onNodeWithContentDescription(text(R.string.mb_prompt_more)).performClick()
        node(R.string.mb_prompts_reset).assertIsNotEnabled()
    }

    @Test
    fun reset_isOnForAnEditedPrompt() {
        show(AppPromptKind.StirThingsUp)
        composeRule.onNodeWithContentDescription(text(R.string.mb_prompt_more)).performClick()
        node(R.string.mb_prompts_reset).assertIsEnabled().performClick()
        assertEquals(listOf<Any>("ask reset"), calls)
    }

    @Test
    fun resetDialog_namesThePrompt() {
        show(AppPromptKind.StirThingsUp, editing(AppPromptKind.StirThingsUp).copy(confirmReset = true))
        composeRule.onNodeWithText(text(R.string.mb_prompts_reset_title, text(R.string.scene_stir))).assertIsDisplayed()
        node(R.string.app_prompt_reset_message).assertIsDisplayed()
        node(R.string.mb_prompts_reset_confirm).performClick()
        node(R.string.lorebook_cancel).performClick()
        assertEquals(listOf<Any>("reset", "cancel reset"), calls)
    }

    @Test
    fun discardDialog_overAnyState_andBothAnswersCallBack() {
        show(AppPromptKind.MindRead, AppPromptEditorContentState.LoadFailed, showDiscard = true)
        node(R.string.discard_changes_title).assertIsDisplayed()
        node(R.string.discard_changes_keep_editing).performClick()
        node(R.string.discard_changes_discard).performClick()
        assertEquals(listOf<Any>("keep", "discard"), calls)
    }

    @Test
    fun saving_locksTheEditor() {
        show(AppPromptKind.MindRead, editing(AppPromptKind.MindRead).copy(text = "New", isWorking = true))
        node(R.string.chat_lorebook_saving).assertIsNotEnabled()
        node(R.string.scene_prompt_every_reply).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun saveFailed_saysSoAboveTheText() {
        show(AppPromptKind.TheirSide, editing(AppPromptKind.TheirSide).copy(text = "New", saveFailed = true))
        node(R.string.app_prompt_save_failed).assertIsDisplayed()
        node(R.string.mb_prompt_save).assertIsEnabled()
    }

    @Test
    fun newer_hasNoSaveAndNoReset() {
        show(AppPromptKind.TheirSide, editing(AppPromptKind.TheirSide).copy(isNewer = true))
        node(R.string.app_prompt_newer).assertIsDisplayed()
        node(R.string.mb_prompt_save).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(text(R.string.mb_prompt_more)).assertDoesNotExist()
    }

    @Test
    fun loadFailed_offersRetry() {
        show(AppPromptKind.MindRead, AppPromptEditorContentState.LoadFailed)
        node(R.string.app_prompts_load_failed).assertIsDisplayed()
        node(R.string.mb_settings_retry).performClick()
        node(R.string.mb_prompt_save).assertDoesNotExist()
        assertEquals(listOf<Any>("retry"), calls)
    }

    @Test
    fun mindReadsInfo() {
        show(AppPromptKind.MindRead)
        openInfo()
        node(R.string.scene_info_mind_read).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.scene_info_how_often_label) + text(R.string.scene_info_how_often)).assertExists()
        composeRule.onNodeWithText(text(R.string.scene_info_format_label) + text(R.string.scene_info_format)).assertExists()
        node(R.string.scene_info_stars).assertExists()
        node(R.string.scene_info_note).assertExists()
    }

    @Test
    fun anActionsInfoNamesIt() {
        show(AppPromptKind.TheirSide)
        openInfo()
        composeRule.onNodeWithText(text(R.string.scene_info_action, text(R.string.scene_side))).assertIsDisplayed()
        node(R.string.scene_info_once).assertIsDisplayed()
        node(R.string.scene_info_note).assertIsDisplayed()
    }

    @Test
    fun aTimePrompt_hasItsExampleAndLabel_andNothingOfMindReads() {
        show(AppPromptKind.KnowsTheTime, editing(AppPromptKind.KnowsTheTime).copy(text = "New"))
        node(R.string.real_time_on).assertIsDisplayed()
        node(R.string.time_prompt_example).assertIsDisplayed()
        // The field below has the same name, for TalkBack.
        composeRule.onAllNodesWithText(text(R.string.time_prompt_label)).onFirst().performScrollTo().assertIsDisplayed()
        node(R.string.app_prompt_names).performScrollTo().assertIsDisplayed()
        node(R.string.scene_prompt_label).assertDoesNotExist()
        node(R.string.scene_prompt_bubble).assertDoesNotExist()
        node(R.string.scene_prompt_how_often).assertDoesNotExist()
        node(R.string.mb_prompt_save).assertIsEnabled().performClick()
        assertEquals(listOf<Any>("save"), calls)
    }

    @Test
    fun theAwayPrompt_hasItsOwnExample_andItsResetNamesIt() {
        show(AppPromptKind.NoticesAway, editing(AppPromptKind.NoticesAway).copy(confirmReset = true))
        node(R.string.time_prompt_example_away).assertExists()
        composeRule.onNodeWithText(text(R.string.mb_prompts_reset_title, text(R.string.real_time_away))).assertIsDisplayed()
        node(R.string.mb_prompts_reset_confirm).performClick()
        assertEquals(listOf<Any>("reset"), calls)
    }

    @Test
    fun theTimePromptsInfo() {
        show(AppPromptKind.KnowsTheTime)
        openInfo()
        composeRule.onNodeWithText(text(R.string.time_info_1, text(R.string.real_time_on))).assertIsDisplayed()
        listOf(R.string.time_info_2, R.string.time_info_3, R.string.time_info_note).forEach { node(it).assertExists() }
        node(R.string.scene_info_note).assertDoesNotExist()
    }

    @Test
    fun theAwayPromptsInfo() {
        show(AppPromptKind.NoticesAway)
        openInfo()
        node(R.string.time_info_away_1).assertIsDisplayed()
        listOf(R.string.time_info_away_2, R.string.time_info_away_3, R.string.time_info_note).forEach { node(it).assertExists() }
    }

    /** Typing opens the keyboard, which moves Save: waits until Save has kept its place for a second. */
    private fun waitForKeyboard() {
        var place = Offset.Unspecified
        var since = SystemClock.uptimeMillis()
        composeRule.waitUntil(timeoutMillis = 15_000) {
            val now = node(R.string.mb_prompt_save).fetchSemanticsNode().positionOnScreen
            if (now != place) {
                place = now
                since = SystemClock.uptimeMillis()
            }
            SystemClock.uptimeMillis() - since >= 1_000
        }
    }

    private fun openInfo() {
        composeRule.onNodeWithContentDescription(text(R.string.app_prompt_info_title)).performClick()
        node(R.string.app_prompt_info_title).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }
}
