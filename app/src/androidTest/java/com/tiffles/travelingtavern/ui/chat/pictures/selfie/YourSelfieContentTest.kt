package com.tiffles.travelingtavern.ui.chat.pictures.selfie

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureToChange
import com.tiffles.travelingtavern.ui.chat.pictures.change.ChangePictureContent
import com.tiffles.travelingtavern.ui.chat.pictures.change.ChangePictureUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The two sheets with what a picture shows: Your selfie and Change it. */
@RunWith(AndroidJUnit4::class)
class YourSelfieContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any?>()

    private fun string(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(string(id, *args))
    private fun show(content: @Composable () -> Unit) = composeRule.setContent { TravelingTavernTheme { content() } }

    private val chat = ChatRef("Ivy.png", "Ivy - 1")
    private val empty = YourSelfieUiState(chat, "a", "Ivy", position = "Ivy looks at the viewer.")

    private fun showSheet(state: YourSelfieUiState) = show {
        YourSelfieContent(state, YourSelfieActions(onOutfit = { calls += it }, onPosition = { calls += "position $it" }, onMake = { calls += "make" }))
    }

    @Test
    fun empty_asksForATextFirst() {
        showSheet(empty)
        text(R.string.your_selfie_written).assertDoesNotExist()
        text(R.string.make_picture_make).performScrollTo().assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction() and hasText(string(R.string.your_selfie_outfit))).performTextInput("A coat")
        composeRule.waitForIdle()
        assertEquals(listOf<Any?>("A coat"), calls)
    }

    @Test
    fun writtenByTheChatAi_canBeMade_andPositionUnfolds() {
        showSheet(empty.copy(checkId = "p1", outfit = "A coat", scene = "A pier"))
        text(R.string.your_selfie_written).assertIsDisplayed()
        text(R.string.your_selfie_not_filled_in).performScrollTo().assertIsDisplayed()
        text(R.string.your_selfie_only_this).assertDoesNotExist()
        composeRule.onNodeWithText("Ivy looks at the viewer.").performScrollTo().performClick()
        text(R.string.your_selfie_only_this).performScrollTo().assertIsDisplayed()
        text(R.string.make_picture_make).performScrollTo().performClick()
        assertEquals(listOf<Any?>("make"), calls)
    }

    @Test
    fun writtenByAConnectionProfile_saysSo() {
        showSheet(empty.copy(checkId = "p1", isByProfile = true, outfit = "A coat"))
        text(R.string.your_selfie_written_profile).assertIsDisplayed()
        text(R.string.your_selfie_written).assertDoesNotExist()
    }

    @Test
    fun anotherPicture_hasOneField_andSaysWhatWentWrong() {
        showSheet(empty.copy(isSelfie = false, checkId = "p1", scene = "A red truck", position = null, problem = PictureStart.Busy))
        text(R.string.your_selfie_outfit).assertDoesNotExist()
        text(R.string.your_selfie_looks).assertDoesNotExist()
        text(R.string.chat_reply_busy).performScrollTo().assertIsDisplayed()
        text(R.string.make_picture_make).performScrollTo().assertIsEnabled()
    }

    @Test
    fun changeIt_saysThatTheFirstOneStays() {
        val picture = PictureToChange.InMessage(chat, "d1", "Ivy", "A red boat")
        show { ChangePictureContent(ChangePictureUiState(picture), onTextChange = { calls += it }, onMake = { calls += "make" }) }
        text(R.string.change_picture_detail, "Ivy").assertIsDisplayed()
        text(R.string.change_picture_cost_another).performScrollTo().assertIsDisplayed()
        text(R.string.change_picture_make_another).performScrollTo().performClick()
        assertEquals(listOf<Any?>("make"), calls)
    }

    @Test
    fun changeIt_onAPictureThatWasNotMade_needsAText() {
        val picture = PictureToChange.Failed(chat, "c1", "Ivy", "A red boat")
        show { ChangePictureContent(ChangePictureUiState(picture, text = " "), onTextChange = {}, onMake = {}) }
        text(R.string.make_picture_make).performScrollTo().assertIsNotEnabled()
        text(R.string.make_picture_cost_service).assertIsDisplayed()
    }
}
