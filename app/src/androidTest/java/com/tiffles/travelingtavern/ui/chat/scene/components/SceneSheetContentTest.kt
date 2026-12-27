package com.tiffles.travelingtavern.ui.chat.scene.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.SceneAction
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.ui.chat.scene.CharacterVoice
import com.tiffles.travelingtavern.ui.chat.scene.SceneProblem
import com.tiffles.travelingtavern.ui.chat.scene.SceneUiState
import com.tiffles.travelingtavern.ui.chat.scene.VoiceSheetUse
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
    private val actions = mutableListOf<SceneAction>()
    private var edits = 0
    private var setUps = 0
    private val sheets = mutableListOf<VoiceSheetUse>()

    private fun show(state: SceneUiState) = composeRule.setContent {
        TravelingTavernTheme {
            SceneSheetContent(
                state = state.copy(isOpen = true, characterName = "Theo"),
                onMindReadChange = { changes += it },
                onAction = { actions += it },
                onEditPrompts = { edits++ },
                onSetUpVoices = { setUps++ },
                onOpenVoiceSheet = { sheets += it }
            )
        }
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

    @Test
    fun theActionsWorkWhileMindReadIsUnknown_eachCallingItsOwn() {
        show(SceneUiState())
        line(R.string.scene_stir).assertIsDisplayed().performClick()
        assertEquals(listOf(SceneAction.StirThingsUp), actions)
        line(R.string.scene_side).assertIsDisplayed().performClick()
        assertEquals(listOf(SceneAction.StirThingsUp, SceneAction.TheirSide), actions)
        assertEquals(emptyList<Boolean>(), changes)
    }

    @Test
    fun voiceNote_asksForOneOnceAVoiceIsChosen_andItsChipChangesIt() {
        show(SceneUiState(mindRead = false, voice = CharacterVoice.Own(Voice("b", 2, "", "Brian"))))
        composeRule.onNodeWithContentDescription(context.getString(R.string.scene_voice_change, "Theo", "Brian"))
            .assertTouchHeightIsEqualTo(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(listOf(VoiceSheetUse.Change), sheets)
        assertEquals(emptyList<SceneAction>(), actions)
        composeRule.onNodeWithText(context.getString(R.string.scene_voice_detail, "Theo")).assertIsDisplayed().performClick()
        assertEquals(listOf(SceneAction.VoiceNote), actions)
        assertEquals(0, setUps)
    }

    @Test
    fun voiceNote_theDefaultVoiceIsNamed_andAnUnknownOneIsNot() {
        var voice by mutableStateOf<CharacterVoice>(CharacterVoice.Default)
        composeRule.setContent {
            TravelingTavernTheme { SceneSheetContent(SceneUiState(characterName = "Theo", voice = voice), {}, {}, {}) }
        }
        line(R.string.scene_voice_default).assertIsDisplayed()
        voice = CharacterVoice.Own(null)
        composeRule.onNodeWithContentDescription(context.getString(R.string.scene_voice_change_unknown, "Theo")).assertIsDisplayed()
    }

    @Test
    fun voiceNote_withNoVoiceChosenOpensTheSheetAndAsksForNothing() {
        show(SceneUiState(mindRead = false, voice = CharacterVoice.NotChosen))
        line(R.string.scene_voice_default).assertDoesNotExist()
        line(R.string.scene_voice).performClick()
        assertEquals(listOf(VoiceSheetUse.GetVoiceNote), sheets)
        assertEquals(emptyList<SceneAction>(), actions)
    }

    @Test
    fun voiceNote_withoutVoicesOnlyOpensWhereTheyAreSetUp() {
        show(SceneUiState(mindRead = false))
        line(R.string.voice_set_up).assertIsDisplayed()
        line(R.string.scene_voice_set_up).assertIsDisplayed().performClick()
        assertEquals(1, setUps)
        assertEquals(emptyList<SceneAction>(), actions)
    }

    @Test
    fun aTapOnARowClosesTheSheetFirst() {
        val calls = mutableListOf<Any>()
        composeRule.setContent {
            TravelingTavernTheme {
                SceneSheet(
                    state = SceneUiState(isOpen = true, characterName = "Theo"),
                    onMindReadChange = {},
                    onAction = { calls += it },
                    onPicture = { calls += "picture" },
                    onEditPrompts = { calls += "edit" },
                    onSetUpVoices = { calls += "voices" },
                    onOpenVoiceSheet = { calls += "sheet" },
                    onDismiss = { calls += "closed" }
                )
            }
        }
        line(R.string.scene_stir).performClick()
        line(R.string.scene_side).performClick()
        line(R.string.scene_voice).performClick()
        line(R.string.make_picture_title).performClick()
        line(R.string.app_prompts_edit).performClick()
        assertEquals(
            listOf("closed", SceneAction.StirThingsUp, "closed", SceneAction.TheirSide, "closed", "voices", "closed", "picture", "closed", "edit"),
            calls
        )
    }

    @Test
    fun picture_isMissingWhenSillyTavernIsTooOld() {
        show(SceneUiState(canHavePictures = false))
        line(R.string.make_picture_title).assertDoesNotExist()
        line(R.string.scene_voice).assertExists()
    }

    @Test
    fun editPrompts_isAButtonThatAlwaysWorks() {
        show(SceneUiState(problem = SceneProblem.LoadFailed))
        line(R.string.app_prompts_edit).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).performClick()
        assertEquals(1, edits)
    }

    @Test
    fun eachActionIsReadAsOneButtonWithItsLine() {
        show(SceneUiState(mindRead = true))
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        // One merged node holds both texts, so finding it by the second line is the same button.
        composeRule.onNodeWithText(context.getString(R.string.scene_stir_detail)).assert(button).assertHasClickAction().performClick()
        composeRule.onNodeWithText(context.getString(R.string.scene_side_detail, "Theo")).assert(button).assertHasClickAction().performClick()
        assertEquals(listOf(SceneAction.StirThingsUp, SceneAction.TheirSide), actions)
    }
}
