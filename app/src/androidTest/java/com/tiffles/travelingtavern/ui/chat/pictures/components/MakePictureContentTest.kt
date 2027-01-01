package com.tiffles.travelingtavern.ui.chat.pictures.components

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tiffles.travelingtavern.domain.model.pictures.PictureKind
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.ui.chat.pictures.MakePictureUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MakePictureContentTest {

    @get:Rule
    val rule = createComposeRule()

    private val good = PictureProfile("a", "Good", PictureService.Google, PictureModel("a", "A", takesPortrait = true))
    private val words = PictureProfile("b", "Words", PictureService.OpenRouter, PictureModel("b", "B", takesPortrait = false))
    private val state = MakePictureUiState(
        isOpen = true,
        characterName = "Ivy",
        settings = PictureSettings(profiles = listOf(good, words), defaultId = "a"),
        profile = good
    )
    private val taps = mutableListOf<Any>()

    private fun show(state: MakePictureUiState, isChatReady: Boolean = true) = rule.setContent {
        TravelingTavernTheme {
            MakePictureContent(
                state = state,
                isChatReady = isChatReady,
                actions = MakePictureActions(
                    onKind = { taps += it },
                    onDescription = { taps += it },
                    onCharacterInIt = { taps += it },
                    onProfile = { taps += it },
                    onMake = { taps += "make" },
                    onSetUp = { taps += "set up" }
                )
            )
        }
    }

    private fun button() = rule.onNodeWithText("Make picture").performScrollTo()

    @Test
    fun aSelfieIsChosen_andTheThreeChoicesReport() {
        show(state)
        rule.onNodeWithText("Selfie").assertIsSelected()
        rule.onNodeWithText("The way Ivy looks in the chat right now", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("The scene").performClick()
        rule.onNodeWithText("Describe it").performClick()
        rule.onAllNodesWithText("Ivy is in it").assertCountEquals(0)
        button().performClick()
        assertEquals(listOf(PictureKind.Scene, PictureKind.Other, "make"), taps)
        rule.onNodeWithText("Your chat AI describes the moment, then the picture service makes one picture. Both may charge for it.").assertExists()
    }

    @Test
    fun onlyTheChosenKindIsExplained() {
        show(state.copy(kind = PictureKind.Scene))
        rule.onNodeWithText("The scene").assertIsSelected()
        rule.onNodeWithText("What is happening in the chat right now").assertIsDisplayed()
        rule.onNodeWithText("The way Ivy looks in the chat right now").assertDoesNotExist()
    }

    @Test
    fun aConnectionProfileThatDescribes_isNamedInTheCost() {
        show(state.copy(profile = good.copy(describer = "c")))
        rule.onNodeWithText("Your connection profile describes the moment, then the picture service makes one picture. Both may charge for it.")
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aConnectionProfileTheUserChecks_isNamedInTheCost() {
        val settings = checkNotNull(state.settings).copy(selfieSetup = SelfieSetup.ChatAiChecked)
        show(state.copy(settings = settings, profile = good.copy(describer = "c")))
        rule.onNodeWithText("Your connection profile may charge for it. You check it before the picture is made.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun anOwnDescription_needsWords_andSaysWhoCharges() {
        show(state.copy(kind = PictureKind.Other, isCharacterInIt = false))
        button().assertIsNotEnabled()
        rule.onNodeWithText("Your picture service may charge for it.").assertExists()
        rule.onNodeWithText("Ivy is in it").performScrollTo().assertIsOff().performClick()
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("a boat")
        rule.waitForIdle()
        assertEquals(listOf(true, "a boat"), taps)
    }

    @Test
    fun aDescriptionWithWords_canBeMade() {
        show(state.copy(kind = PictureKind.Other, description = "a boat"))
        button().assertIsEnabled()
    }

    @Test
    fun aModelThatOnlyReadsWords_saysSo_andIsNoObstacle() {
        show(state.copy(profile = words, hasLooks = true))
        rule.onNodeWithText("This model can't be given Ivy's portrait. It only reads words, so the picture may not look like Ivy.")
            .performScrollTo().assertIsDisplayed()
        button().assertIsEnabled()
    }

    @Test
    fun withoutLooks_aModelThatOnlyReadsWordsNamesThem() {
        show(state.copy(profile = words))
        rule.onNodeWithText("Fill in Ivy's Looks first: Edit character → ⋮ → Picture settings.", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun fullSillyTavernsSetup_mayNotUseThePortrait() {
        show(state.copy(profile = PictureProfile("f", "Full", PictureService.FullSillyTavern, PictureModel.None), hasLooks = true))
        rule.onNodeWithText("Ivy's portrait may not be used, so the picture may not look like Ivy.").performScrollTo().assertIsDisplayed()
        button().assertIsEnabled()
    }

    @Test
    fun anotherProfileCanBePicked() {
        show(state)
        rule.onNodeWithContentDescription("Picture profile: Good").performScrollTo().performClick()
        rule.onNodeWithText("Words").performClick()
        assertEquals(listOf("b"), taps)
    }

    @Test
    fun whileAnotherPictureIsMade_itWaits() {
        show(state.copy(isMaking = true))
        button().assertIsNotEnabled()
        rule.onNodeWithText("A picture is being made.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun withoutAChat_itWaits() {
        show(state, isChatReady = false)
        button().assertIsNotEnabled()
    }

    @Test
    fun withoutAProfile_onlyTheWayToSetOneUp() {
        show(state.copy(settings = PictureSettings(), profile = null))
        rule.onAllNodesWithText("Make picture").assertCountEquals(0)
        rule.onNodeWithText("Set up pictures").performClick()
        assertEquals(listOf("set up"), taps)
    }

    @Test
    fun anOlderSillyTavern_onlySaysSo() {
        show(state.copy(settings = PictureSettings(isSupported = false), profile = null))
        rule.onNodeWithText("Pictures need SillyTavern 1.19.1 or newer. Update SillyTavern on your computer.").assertIsDisplayed()
        rule.onAllNodesWithText("Set up pictures").assertCountEquals(0)
    }
}
