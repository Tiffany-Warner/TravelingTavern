package com.tiffles.travelingtavern.ui.chat.display.background

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackground
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The background's card on Chat display, its sheet, and the question before it is removed. */
@RunWith(AndroidJUnit4::class)
class ChatBackgroundTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val taps = mutableListOf<String>()
    private val background = ChatBackground("file:///shown", "file:///whole", PhotoCrop.Full, originalAspect = 1f, brightness = 1f)
    private val actions = ChatBackgroundActions(
        onEdit = { taps += "edit" }, onChoosePhoto = { taps += "photos" }, onBrowseFiles = { taps += "files" }, onUsePortrait = { taps += "portrait" },
        onAskToRemove = { taps += "ask" }, onRemove = { taps += "remove" }, onCancelRemove = { taps += "keep" }
    )

    private fun sheet(state: ChatBackgroundUiState) =
        composeRule.setContent { TravelingTavernTheme { ChatBackgroundSheetContent(state, windowAspect = 9f / 20f, actions = actions) } }

    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(context.getString(id, *args))

    @Test
    fun theCard_saysWhoseChat_andOpensTheSheet() {
        composeRule.setContent { TravelingTavernTheme { ChatBackgroundSection("Ivy", pictureUri = null, onOpen = { taps += "open" }) } }
        text(R.string.chat_background_line_name, "Ivy").assertIsDisplayed()
        text(R.string.chat_background_title).performClick()
        assertEquals(listOf("open"), taps)
    }

    @Test
    fun withoutOne_onlyTheChoicesAreThere() {
        sheet(ChatBackgroundUiState("Ivy", portraitUrl = "portrait"))
        text(R.string.picture_choose_photos).performScrollTo().performClick()
        text(R.string.picture_browse_files).performScrollTo().performClick()
        text(R.string.chat_background_use_portrait, "Ivy").performScrollTo().performClick()
        assertEquals(listOf("photos", "files", "portrait"), taps)
        text(R.string.chat_background_edit).assertDoesNotExist()
        text(R.string.chat_background_remove).assertDoesNotExist()
    }

    @Test
    fun withOne_itShows_andCanBeEditedAndRemoved() {
        sheet(ChatBackgroundUiState("Ivy", background))
        composeRule.onNodeWithContentDescription(context.getString(R.string.chat_background_picture)).assertExists()
        text(R.string.chat_background_edit).performScrollTo().performClick()
        text(R.string.chat_background_remove).performScrollTo().performClick()
        assertEquals(listOf("edit", "ask"), taps)
        text(R.string.chat_background_use_portrait, "Ivy").assertDoesNotExist()
    }

    @Test
    fun whileItIsSaved_nothingCanBeTapped() {
        sheet(ChatBackgroundUiState("Ivy", background, portraitUrl = "portrait", isWorking = true))
        listOf(R.string.chat_background_edit, R.string.picture_choose_photos, R.string.picture_browse_files, R.string.chat_background_remove)
            .forEach { text(it).assertIsNotEnabled() }
    }

    @Test
    fun whatWentWrong_isSaid() {
        sheet(ChatBackgroundUiState("Ivy", problem = ChatBackgroundProblem.Unreadable))
        text(R.string.chat_background_unreadable).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun removing_asksFirst() {
        composeRule.setContent { TravelingTavernTheme { ChatBackgroundDialogs(ChatBackgroundUiState("Ivy", background, isRemoving = true), 9f / 20f, actions) } }
        text(R.string.chat_background_remove_title).assertIsDisplayed()
        text(R.string.lorebook_cancel).performClick()
        text(R.string.chat_background_remove_action).performClick()
        assertEquals(listOf("keep", "remove"), taps)
    }
}
