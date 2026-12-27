package com.tiffles.travelingtavern.ui.chat.pictures.large

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.OpenPicture
import com.tiffles.travelingtavern.domain.model.pictures.ShownPicture
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A picture shown large: its arrows, its menu and the dialog. */
@RunWith(AndroidJUnit4::class)
class LargePictureContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any?>()

    private fun string(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(string(id, *args))
    private fun icon(id: Int) = composeRule.onNodeWithContentDescription(string(id))
    private fun show(content: @Composable () -> Unit) = composeRule.setContent { TravelingTavernTheme { content() } }

    private fun showPicture(index: Int, count: Int, change: LargePictureUiState.() -> LargePictureUiState = { this }) {
        val picture = OpenPicture(ChatRef("Ivy.png", "Ivy - 1"), "d1", "Ivy", index, List(count) { ShownPicture("p$it", "", "A red boat $it") })
        show {
            LargePictureContent(
                state = LargePictureUiState(picture).change(),
                actions = LargePictureActions(
                    onBack = { calls += "back" },
                    onPrevious = { calls += "previous" },
                    onNext = { calls += "next" },
                    onSave = { calls += "save" },
                    onCopy = { calls += "copy" },
                    onChange = { calls += "change" },
                    onAskToDelete = { calls += "ask" },
                    onDelete = { calls += "delete" },
                    onKeep = { calls += "keep" }
                )
            )
        }
    }

    @Test
    fun onePicture_hasNoArrows_andEveryButtonWorks() {
        showPicture(index = 0, count = 1)
        icon(R.string.large_picture_next).assertDoesNotExist()
        composeRule.onNodeWithText("A red boat 0").performScrollTo().assertIsDisplayed()
        icon(R.string.large_picture_save).performClick()
        icon(R.string.chat_more).performClick()
        text(R.string.large_picture_copy).performClick()
        icon(R.string.chat_more).performClick()
        text(R.string.large_picture_delete).performClick()
        text(R.string.large_picture_change).performScrollTo().performClick()
        icon(R.string.chat_back).performClick()
        assertEquals(listOf<Any?>("save", "copy", "ask", "change", "back"), calls)
    }

    @Test
    fun aDeletedPicture_saysSo_withoutRetry() {
        show { NotLoaded(isGone = true, onRetry = { calls += "retry" }) }
        text(R.string.large_picture_gone).assertIsDisplayed()
        text(R.string.large_picture_retry).assertDoesNotExist()
    }

    @Test
    fun aPictureThatDidNotLoad_canBeTriedAgain() {
        show { NotLoaded(isGone = false, onRetry = { calls += "retry" }) }
        text(R.string.large_picture_not_loaded).assertIsDisplayed()
        text(R.string.large_picture_retry).performClick()
        assertEquals(listOf<Any?>("retry"), calls)
    }

    @Test
    fun threePictures_sayWhichOneShows() {
        showPicture(index = 1, count = 3)
        text(R.string.large_picture_number, 2, 3).assertIsDisplayed()
        icon(R.string.large_picture_previous).performClick()
        icon(R.string.large_picture_next).performClick()
        assertEquals(listOf<Any?>("previous", "next"), calls)
    }

    @Test
    fun theLastPicture_hasNoNext() {
        showPicture(index = 2, count = 3)
        icon(R.string.large_picture_next).assertIsNotEnabled()
        icon(R.string.large_picture_previous).assertIsEnabled()
    }

    @Test
    fun turnedSideways_thePictureLeavesRoomForTheRest() {
        composeRule.setContent {
            TravelingTavernTheme {
                LargePictureContent(
                    state = LargePictureUiState(OpenPicture(ChatRef("Ivy.png", "Ivy - 1"), "d1", "Ivy", 1, List(3) { ShownPicture("p$it", "", "A red boat $it") })),
                    actions = LargePictureActions(),
                    modifier = Modifier.requiredSize(width = 400.dp, height = 320.dp)
                )
            }
        }
        icon(R.string.large_picture_next).assertIsDisplayed()
        composeRule.onNodeWithText("A red boat 1").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun whileSaving_saveIsOff() {
        showPicture(index = 0, count = 1) { copy(isTaking = true) }
        icon(R.string.large_picture_save).assertIsNotEnabled()
    }

    @Test
    fun theDialog_deletesOnlyWithDelete() {
        showPicture(index = 0, count = 1) { copy(asksToDelete = true) }
        text(R.string.large_picture_delete_title).assertIsDisplayed()
        text(R.string.large_picture_delete_message).assertIsDisplayed()
        text(R.string.large_picture_delete).performClick()
        assertEquals(listOf<Any?>("delete"), calls)
    }
}
