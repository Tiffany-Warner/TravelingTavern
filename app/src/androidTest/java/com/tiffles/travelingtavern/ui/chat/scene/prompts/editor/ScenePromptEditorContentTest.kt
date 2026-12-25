package com.tiffles.travelingtavern.ui.chat.scene.prompts.editor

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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptKind
import com.tiffles.travelingtavern.ui.chat.scene.prompts.previewScenePrompts
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScenePromptEditorContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any>()

    private fun text(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private fun node(id: Int) = composeRule.onNodeWithText(text(id))

    private fun editing(kind: ScenePromptKind) =
        ScenePromptEditorContentState.Editing(previewScenePrompts().first { it.kind == kind })

    private fun show(kind: ScenePromptKind, content: ScenePromptEditorContentState = editing(kind), showDiscard: Boolean = false) =
        composeRule.setContent {
            TravelingTavernTheme {
                ScenePromptEditorContent(
                    ScenePromptEditorUiState(kind, content, showDiscard),
                    ScenePromptEditorActions(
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
        show(ScenePromptKind.MindRead)
        node(R.string.scene_mind_read).assertIsDisplayed()
        node(R.string.mb_prompt_save).assertIsNotEnabled()
        node(R.string.scene_prompt_names).performScrollTo().assertIsDisplayed()
        node(R.string.scene_prompt_bubble).performScrollTo().assertIsDisplayed()
        node(R.string.scene_prompt_every_other).performScrollTo().assertIsSelected()
        node(R.string.scene_prompt_every_reply).assertIsNotSelected().performClick()
        node(R.string.scene_prompt_every_third).assertIsNotSelected().performClick()
        assertEquals(listOf<Any>(HowOften.EveryReply, HowOften.EveryThird), calls)
    }

    @Test
    fun anAction_hasNoHowOften_andAChangeCanBeSaved() {
        val state = editing(ScenePromptKind.StirThingsUp)
        show(ScenePromptKind.StirThingsUp, state.copy(text = "Something new"))
        node(R.string.scene_prompt_names).performScrollTo().assertIsDisplayed()
        node(R.string.scene_prompt_bubble).assertDoesNotExist()
        node(R.string.scene_prompt_how_often).assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Rain")
        node(R.string.mb_prompt_save).assertIsEnabled().performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("Rain", "save"), calls) }
    }

    @Test
    fun reset_isOffForAnOriginal() {
        show(ScenePromptKind.MindRead)
        composeRule.onNodeWithContentDescription(text(R.string.mb_prompt_more)).performClick()
        node(R.string.mb_prompts_reset).assertIsNotEnabled()
    }

    @Test
    fun reset_isOnForAnEditedPrompt() {
        show(ScenePromptKind.StirThingsUp)
        composeRule.onNodeWithContentDescription(text(R.string.mb_prompt_more)).performClick()
        node(R.string.mb_prompts_reset).assertIsEnabled().performClick()
        assertEquals(listOf<Any>("ask reset"), calls)
    }

    @Test
    fun resetDialog_namesThePrompt() {
        show(ScenePromptKind.StirThingsUp, editing(ScenePromptKind.StirThingsUp).copy(confirmReset = true))
        composeRule.onNodeWithText(text(R.string.mb_prompts_reset_title, text(R.string.scene_stir))).assertIsDisplayed()
        node(R.string.scene_prompt_reset_message).assertIsDisplayed()
        node(R.string.mb_prompts_reset_confirm).performClick()
        node(R.string.lorebook_cancel).performClick()
        assertEquals(listOf<Any>("reset", "cancel reset"), calls)
    }

    @Test
    fun discardDialog_overAnyState() {
        show(ScenePromptKind.MindRead, ScenePromptEditorContentState.LoadFailed, showDiscard = true)
        node(R.string.discard_changes_title).assertIsDisplayed()
    }

    @Test
    fun saving_locksTheEditor() {
        show(ScenePromptKind.MindRead, editing(ScenePromptKind.MindRead).copy(text = "New", isWorking = true))
        node(R.string.chat_lorebook_saving).assertIsNotEnabled()
        node(R.string.scene_prompt_every_reply).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun saveFailed_saysSoAboveTheText() {
        show(ScenePromptKind.TheirSide, editing(ScenePromptKind.TheirSide).copy(text = "New", saveFailed = true))
        node(R.string.scene_prompt_save_failed).assertIsDisplayed()
        node(R.string.mb_prompt_save).assertIsEnabled()
    }

    @Test
    fun newer_hasNoSaveAndNoReset() {
        show(ScenePromptKind.TheirSide, editing(ScenePromptKind.TheirSide).copy(isNewer = true))
        node(R.string.scene_prompt_newer).assertIsDisplayed()
        node(R.string.mb_prompt_save).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(text(R.string.mb_prompt_more)).assertDoesNotExist()
    }

    @Test
    fun loadFailed_offersRetry() {
        show(ScenePromptKind.MindRead, ScenePromptEditorContentState.LoadFailed)
        node(R.string.scene_prompts_load_failed).assertIsDisplayed()
        node(R.string.mb_settings_retry).performClick()
        node(R.string.mb_prompt_save).assertDoesNotExist()
        assertEquals(listOf<Any>("retry"), calls)
    }

    @Test
    fun mindReadsInfo() {
        show(ScenePromptKind.MindRead)
        openInfo()
        node(R.string.scene_info_mind_read).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.scene_info_how_often_label) + text(R.string.scene_info_how_often)).assertExists()
        composeRule.onNodeWithText(text(R.string.scene_info_format_label) + text(R.string.scene_info_format)).assertExists()
        node(R.string.scene_info_stars).assertExists()
        node(R.string.scene_info_note).assertExists()
    }

    @Test
    fun anActionsInfoNamesIt() {
        show(ScenePromptKind.TheirSide)
        openInfo()
        composeRule.onNodeWithText(text(R.string.scene_info_action, text(R.string.scene_side))).assertIsDisplayed()
        node(R.string.scene_info_once).assertIsDisplayed()
        node(R.string.scene_info_note).assertIsDisplayed()
    }

    private fun openInfo() {
        composeRule.onNodeWithContentDescription(text(R.string.scene_info_title)).performClick()
        node(R.string.scene_info_title).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }
}
