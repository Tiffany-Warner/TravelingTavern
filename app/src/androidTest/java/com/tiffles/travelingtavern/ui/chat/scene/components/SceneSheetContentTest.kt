package com.tiffles.travelingtavern.ui.chat.scene.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.chat.scene.SceneProblem
import com.tiffles.travelingtavern.ui.chat.scene.SceneUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SceneSheetContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val changes = mutableListOf<Boolean>()

    private fun show(state: SceneUiState) = composeRule.setContent {
        TravelingTavernTheme { SceneSheetContent(state = state.copy(isOpen = true, characterName = "Theo"), onMindReadChange = { changes += it }) }
    }

    private fun line(id: Int) = composeRule.onNodeWithText(context.getString(id))
    private val switch get() = line(R.string.scene_mind_read)

    @Test
    fun loading_theSwitchIsOffAndDisabled() {
        show(SceneUiState())
        composeRule.onNodeWithText(context.getString(R.string.scene_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.scene_mind_read_detail, "Theo")).assertIsDisplayed()
        switch.assertIsOff().assertIsNotEnabled().performClick()
        assertEquals(emptyList<Boolean>(), changes)
    }

    @Test
    fun on_aTapTurnsItOff() {
        show(SceneUiState(mindRead = true))
        switch.assertIsOn().assertIsEnabled().performClick()
        assertEquals(listOf(false), changes)
        line(R.string.scene_not_saved).assertDoesNotExist()
    }

    @Test
    fun saving_showsTheNewStateDisabled() {
        show(SceneUiState(mindRead = true, isSaving = true))
        switch.assertIsOn().assertIsNotEnabled()
    }

    @Test
    fun notSaved_saysSoAndCanBeTriedAgain() {
        show(SceneUiState(mindRead = false, problem = SceneProblem.NotSaved))
        line(R.string.scene_not_saved).assertIsDisplayed()
        switch.assertIsOff().performClick()
        assertEquals(listOf(true), changes)
    }

    @Test
    fun busy_saysToWaitForTheReply() {
        show(SceneUiState(mindRead = false, problem = SceneProblem.Busy))
        line(R.string.scene_busy).assertIsDisplayed()
        switch.assertIsEnabled()
    }

    @Test
    fun couldntLoad_saysSoWithTheSwitchDisabled() {
        show(SceneUiState(problem = SceneProblem.LoadFailed))
        line(R.string.scene_load_failed).assertIsDisplayed()
        switch.assertIsNotEnabled()
    }
}
