package com.tiffles.travelingtavern.ui.chat.visualnovel

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.ui.chat.ChatActions
import com.tiffles.travelingtavern.ui.chat.ChatContent
import com.tiffles.travelingtavern.ui.chat.ChatUiState
import com.tiffles.travelingtavern.ui.theme.BackgroundDark
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The smiley in Chat's top bar, and the bars over a picture. */
@RunWith(AndroidJUnit4::class)
class ChatVisualNovelTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val ivy = CharacterSummary("Ivy.png", "Ivy", avatarUrl = "", portraitUrl = "", lastChatAt = null)
    private val isOn = mutableStateOf<Boolean?>(false)
    private var taps = 0

    private val smiley get() = composeRule.onNodeWithContentDescription(context.getString(R.string.visual_novel_title))

    private fun show(state: ChatUiState) = composeRule.setContent {
        TravelingTavernTheme {
            ChatContent(
                uiState = state,
                input = "Half a thought",
                actions = ChatActions(onToggleVisualNovel = { taps++ }),
                visualNovelOn = isOn.value,
                pictureBase = BackgroundDark.takeIf { isOn.value == true }
            )
        }
    }

    @Test
    fun theSmiley_isASwitchWithItsState() {
        show(ChatUiState.Ready(ivy))
        smiley.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertIsOff().performClick()
        assertEquals(1, taps)
        isOn.value = true
        smiley.assertIsOn()
    }

    @Test
    fun turningTheModeOn_keepsWhatIsInTheMessageBox() {
        show(ChatUiState.Ready(ivy))
        // Focus is the field's own: it would be gone if the bar were made anew.
        composeRule.onNodeWithText("Half a thought").performClick().assertIsFocused()
        isOn.value = true
        composeRule.onNodeWithText("Half a thought").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("Ivy").assertIsDisplayed()
    }

    @Test
    fun whileTheChatOpens_itCantBeTapped() {
        show(ChatUiState.Loading(ivy))
        smiley.assertIsNotEnabled()
    }

    @Test
    fun beforeItIsKnownWhetherTheModeIsOn_itIsntThere() {
        isOn.value = null
        show(ChatUiState.Ready(ivy))
        smiley.assertDoesNotExist()
        isOn.value = false
        smiley.assertIsEnabled()
    }

    @Test
    fun withoutACharacter_itIsntThere() {
        show(ChatUiState.NotFound)
        smiley.assertDoesNotExist()
    }
}
