package com.tiffles.travelingtavern.ui.chat.components

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.domain.model.voice.VoiceRecording
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState
import com.tiffles.travelingtavern.ui.chat.voice.components.VoiceNoteActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private var text by mutableStateOf("")
    private var isFieldFocused = false
    private lateinit var focusManager: FocusManager
    private val longName = "Lady Evangeline Montgomery-Whitmore of the Northern Reaches"

    private fun show(
        personaName: String? = "Mira",
        mindReadOn: Boolean = false,
        generating: Boolean = false,
        enabled: Boolean = true,
        fontScale: Float = 1f,
        voiceNote: VoiceNoteUiState = VoiceNoteUiState.Idle,
        isEditingMessage: Boolean = false,
        isTyping: () -> Boolean = { false }
    ) = composeRule.setContent {
        focusManager = LocalFocusManager.current
        TravelingTavernTheme {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ChatInputBar(
                    text = text, generating = generating, canSend = false,
                    onTextChange = { text = it }, onSend = {}, onWriteForMe = { calls += "writeForMe" }, onStop = { calls += "stop" },
                    modifier = Modifier.width(WIDTH),
                    persona = personaName?.let { Persona("1.png", it, "", "", null, isActive = true, isDefault = false) },
                    onPersonaClick = { calls += "persona" },
                    mindReadOn = mindReadOn, chatShown = enabled,
                    onSceneClick = { calls += "scene" },
                    isTyping = isTyping(),
                    onFieldFocusChange = { isFieldFocused = it },
                    voiceNote = voiceNote,
                    voiceNoteActions = VoiceNoteActions(onStart = { calls += "voice" }),
                    isEditingMessage = isEditingMessage,
                    onFinishEdit = { calls += if (it) "save" else "cancel" }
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
    fun whileAReplyIsWritten_sceneAndVoiceNoteAreDisabled() {
        show(generating = true)
        scene().assertIsNotEnabled()
        mic().assertIsNotEnabled()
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

    @Test
    fun whileAMessageIsEdited_itsBarStandsInForTheField() {
        show(isEditingMessage = true, fontScale = 2f)
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
        scene().assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.chat_edit_save)).assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.chat_edit_cancel)).assertIsDisplayed().performClick()
        assertEquals(listOf("save", "cancel"), calls)
    }

    @Test
    fun aReplyWrittenDuringAnEdit_canStillBeStopped() {
        show(isEditingMessage = true, generating = true)
        composeRule.onNodeWithText(context.getString(R.string.chat_edit_save)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.chat_stop)).performClick()
        assertEquals(listOf("stop"), calls)
    }

    @Test
    fun aRecordingStaysInSight_whileAMessageIsEdited() {
        show(isEditingMessage = true, voiceNote = VoiceNoteUiState.Sending(VoiceRecording("1", 6.seconds, listOf(10, 90))))
        composeRule.onNodeWithText(context.getString(R.string.chat_edit_save)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.own_voice_sending)).assertIsDisplayed()
    }

    private fun mic() = composeRule.onNodeWithContentDescription(context.getString(R.string.own_voice_record))
    private fun more() = composeRule.onNodeWithContentDescription(context.getString(R.string.own_voice_show_more))
    private fun persona() = composeRule.onNodeWithContentDescription(context.getString(R.string.personas_chip, "Mira"))

    @Test
    fun theMicrophone_isBesideTheField_andStartsWithATap() {
        show()
        val bounds = mic().assertIsDisplayed().assertIsEnabled().assertTouchHeightIsEqualTo(48.dp).getUnclippedBoundsInRoot()
        assertTrue(bounds.right <= composeRule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot().left)
        mic().performClick()
        assertEquals(listOf("voice"), calls)
    }

    @Test
    fun theMicrophone_staysOnTheFieldsLastLine() {
        text = "One\ntwo\nthree\nfour"
        show()
        val field = composeRule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        val bounds = mic().getUnclippedBoundsInRoot()
        assertTrue("$bounds beside the end of $field", bounds.bottom <= field.bottom && bounds.bottom >= field.bottom - 8.dp)
    }

    private fun wand() = composeRule.onNodeWithContentDescription(context.getString(R.string.chat_write_for_me))

    @Test
    fun writeForMe_isInFrontOfTheText_awayFromSend_onTheLastLine() {
        text = "One\ntwo\nthree\nfour"
        show()
        val field = composeRule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        val send = composeRule.onNodeWithContentDescription(context.getString(R.string.chat_send)).getUnclippedBoundsInRoot()
        val bounds = wand().assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$bounds beside the microphone", bounds.left >= mic().getUnclippedBoundsInRoot().right)
        assertTrue("$bounds ends before the text of $field starts", bounds.right <= field.left + 56.dp)
        assertTrue("$bounds far from Send, $send", send.left - bounds.right >= 100.dp)
        assertTrue("$bounds beside the end of $field", bounds.bottom <= field.bottom && bounds.bottom >= field.bottom - 16.dp)
    }

    @Test
    fun aTapJustOutsideWriteForMe_isATapToType() {
        show()
        val wand = wand().getUnclippedBoundsInRoot()
        assertEquals("a small circle", listOf(32f, 32f), listOf((wand.right - wand.left).value, (wand.bottom - wand.top).value))
        val middle = DpOffset((wand.left + wand.right) / 2, (wand.top + wand.bottom) / 2)
        val besideIt = listOf(
            DpOffset(wand.left - 4.dp, middle.y), DpOffset(wand.right + 4.dp, middle.y),
            DpOffset(middle.x, wand.top - 4.dp), DpOffset(middle.x, wand.bottom + 4.dp)
        )
        besideIt.forEach { spot ->
            composeRule.runOnIdle { focusManager.clearFocus() }
            composeRule.waitForIdle()
            assertFalse(isFieldFocused)
            composeRule.onRoot().performTouchInput { click(Offset(spot.x.toPx(), spot.y.toPx())) }
            composeRule.waitForIdle()
            assertTrue("a tap at $spot opens the field", isFieldFocused)
        }
        assertEquals(emptyList<String>(), calls)
        wand().performClick()
        assertEquals(listOf("writeForMe"), calls)
    }

    @Test
    fun whileRecording_theBarIsInPlaceOfTheFieldAndTheChips() {
        show(voiceNote = VoiceNoteUiState.Recording(6.seconds))
        composeRule.onNodeWithText("0:06").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
        listOf(mic(), scene(), persona()).forEach { it.assertDoesNotExist() }
    }

    @Test
    fun whileTyping_onlyTheFieldIsThere_untilTheArrowOrAClosedKeyboard() {
        var isTyping by mutableStateOf(false)
        show(isTyping = { isTyping })
        val field = composeRule.onNode(hasSetTextAction())
        field.performClick()
        isTyping = true
        listOf(mic(), scene(), persona()).forEach { it.assertDoesNotExist() }
        val width = field.getUnclippedBoundsInRoot()

        more().assertIsDisplayed().performClick()
        listOf(mic(), scene(), persona()).forEach { it.assertIsDisplayed() }
        more().assertDoesNotExist()
        assertEquals("the field stays where it is", width, field.getUnclippedBoundsInRoot())

        field.performTextInput("I")
        listOf(mic(), scene(), persona()).forEach { it.assertDoesNotExist() }
        assertTrue("the field keeps its focus", isFieldFocused)

        isTyping = false
        listOf(mic(), scene(), persona()).forEach { it.assertIsDisplayed() }
        isTyping = true
        more().assertIsDisplayed()
        assertEquals("I", text)
        assertEquals(emptyList<String>(), calls)
    }

    private companion object {
        val WIDTH = 360.dp
    }
}
