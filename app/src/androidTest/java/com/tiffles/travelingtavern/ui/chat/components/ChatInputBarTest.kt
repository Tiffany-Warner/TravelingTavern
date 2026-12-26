package com.tiffles.travelingtavern.ui.chat.components

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class ChatInputBarTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()
    private val longName = "Lady Evangeline Montgomery-Whitmore of the Northern Reaches"

    private fun show(
        personaName: String? = "Mira",
        mindReadOn: Boolean = false,
        generating: Boolean = false,
        enabled: Boolean = true,
        fontScale: Float = 1f,
        voiceNote: VoiceNoteUiState = VoiceNoteUiState.Idle
    ) = composeRule.setContent {
        TravelingTavernTheme {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ChatInputBar(
                    text = "", generating = generating, canSend = false,
                    onTextChange = {}, onSend = {}, onWriteForMe = {}, onStop = {},
                    modifier = Modifier.width(WIDTH),
                    persona = personaName?.let { Persona("1.png", it, "", "", null, isActive = true, isDefault = false) },
                    onPersonaClick = { calls += "persona" },
                    mindReadOn = mindReadOn, chatShown = enabled,
                    onSceneClick = { calls += "scene" },
                    voiceNote = voiceNote,
                    voiceNoteActions = VoiceNoteActions(onStart = { calls += "voice" })
                )
            }
        }
    }

    private fun scene(label: Int = R.string.scene_title) = composeRule.onNodeWithContentDescription(context.getString(label))

    @Test
    fun off_itSaysSceneAndOpens() {
        show()
        scene().assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(listOf("scene"), calls)
    }

    @Test
    fun on_talkBackHearsThatMindReadIsOn() {
        show(mindReadOn = true)
        scene(R.string.scene_chip_mind_read_on).assertIsDisplayed().performClick()
        assertEquals(listOf("scene"), calls)
    }

    @Test
    fun whileAReplyIsWritten_itIsDisabled() {
        show(generating = true)
        scene().assertIsNotEnabled()
    }

    @Test
    fun beforeTheChatShows_itIsDisabledAndStandsAlone_andSoIsWriteForMe() {
        show(personaName = null, enabled = false)
        scene().assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(context.getString(R.string.chat_write_for_me)).assertIsNotEnabled()
    }

    @Test
    fun aLongPersonaName_leavesSceneWhole_alsoAtTheLargestFont() {
        show(personaName = longName, fontScale = 2f)
        val chip = scene().assertIsDisplayed().getUnclippedBoundsInRoot()
        val persona = composeRule.onNodeWithContentDescription(context.getString(R.string.personas_chip, longName)).getUnclippedBoundsInRoot()
        assertTrue("Scene stays on the screen: $chip", chip.right <= WIDTH - 8.dp)
        assertTrue("Scene keeps its icon and word: $chip", chip.right - chip.left >= 100.dp)
        assertTrue("beside the persona, not over it", persona.right <= chip.left)
    }

    @Test
    fun itsTouchAreaIsLargeEnough_andNeverReachesTheMessageField() {
        show()
        scene().assertTouchHeightIsEqualTo(48.dp)
        val field = composeRule.onNode(hasSetTextAction())
        field.performTouchInput { listOf(center, bottomLeft.copy(y = bottom - 1f), bottomCenter.copy(y = bottom - 1f)).forEach { down(it); up() } }
        assertEquals(emptyList<String>(), calls)
        // The top of the 48 dp row, above the chip itself, belongs to the chip.
        scene().performTouchInput { down(center.copy(y = -4.dp.toPx())); up() }
        assertEquals(listOf("scene"), calls)
    }

    private fun voice() = composeRule.onNodeWithContentDescription(context.getString(R.string.own_voice_chip))

    @Test
    fun theVoiceNoteChip_startsWithATap() {
        show()
        voice().assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(listOf("voice"), calls)
    }

    @Test
    fun whileAReplyIsWritten_noVoiceNoteStarts() {
        show(generating = true)
        voice().assertIsNotEnabled()
    }

    @Test
    fun whileRecording_theBarIsInPlaceOfTheField_andTheChipsWait() {
        show(voiceNote = VoiceNoteUiState.Recording(6.seconds))
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
        composeRule.onNodeWithText("0:06").assertIsDisplayed()
        voice().assertIsNotEnabled()
        scene().assertIsNotEnabled()
    }

    @Test
    fun aLongPersonaName_leavesAllThreeOnTheScreen() {
        show(personaName = longName)
        val chip = voice().assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("on the screen: $chip", chip.right <= WIDTH - 8.dp)
        assertTrue("beside Scene, not over it", scene().getUnclippedBoundsInRoot().right <= chip.left)
    }

    @Test
    fun atTheLargestFont_theRowScrollsToTheVoiceNote() {
        show(personaName = longName, fontScale = 2f)
        voice().performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf("voice"), calls)
    }

    private companion object {
        val WIDTH = 360.dp
    }
}
