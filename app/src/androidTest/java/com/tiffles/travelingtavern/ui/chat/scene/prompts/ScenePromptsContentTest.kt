package com.tiffles.travelingtavern.ui.chat.scene.prompts

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptKind
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScenePromptsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any>()

    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun show(state: ScenePromptsUiState) = composeRule.setContent {
        TravelingTavernTheme {
            ScenePromptsContent(state, onBack = { calls += "back" }, onRetry = { calls += "retry" }, onOpen = { calls += it })
        }
    }

    @Test
    fun eachRowSaysWhetherItIsEdited_andOpensItsOwn() {
        show(ScenePromptsUiState.Ready(previewScenePrompts()))
        composeRule.onNodeWithText(text(R.string.scene_prompts_intro)).assertIsDisplayed()
        val original = text(R.string.scene_prompts_original)
        composeRule.onNodeWithText(text(R.string.scene_mind_read)).assertTextEquals(text(R.string.scene_mind_read), original).performClick()
        composeRule.onNodeWithText(text(R.string.scene_stir))
            .assertTextEquals(text(R.string.scene_stir), text(R.string.scene_prompts_edited)).performClick()
        composeRule.onNodeWithText(text(R.string.scene_side)).assertTextEquals(text(R.string.scene_side), original).performClick()
        composeRule.onNodeWithContentDescription(text(R.string.chat_back)).performClick()
        assertEquals(ScenePromptKind.entries + "back", calls)
    }

    @Test
    fun loading_showsNoRows() {
        show(ScenePromptsUiState.Loading)
        composeRule.onAllNodesWithText(text(R.string.scene_mind_read)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.scene_prompts_load_failed)).assertCountEquals(0)
    }

    @Test
    fun loadFailed_offersRetry() {
        show(ScenePromptsUiState.LoadFailed)
        composeRule.onNodeWithText(text(R.string.scene_prompts_load_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_retry)).performClick()
        assertEquals(listOf<Any>("retry"), calls)
    }
}
