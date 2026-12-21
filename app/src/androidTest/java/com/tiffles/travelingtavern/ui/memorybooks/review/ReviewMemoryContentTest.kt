package com.tiffles.travelingtavern.ui.memorybooks.review

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryScene
import com.tiffles.travelingtavern.ui.components.KeywordDraft
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReviewMemoryContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val state = ReviewMemoryUiState.Reviewing(
        previewId = 1,
        title = "The keeper's warning",
        content = "Mara met the keeper at dusk.",
        keywords = KeywordDraft(keywords = listOf("lighthouse", "logbook")),
        titleLocked = false,
        scene = MemoryScene(firstMessage = 120, lastMessage = 160, messageCount = 41, profile = "Main")
    )

    private val calls = mutableListOf<String>()

    private fun show(uiState: ReviewMemoryUiState) = composeRule.setContent {
        TravelingTavernTheme {
            ReviewMemoryContent(
                uiState = uiState,
                actions = ReviewMemoryActions(
                    onSave = { calls += "save" },
                    onDiscard = { calls += "discard" },
                    onConfirmDiscard = { calls += "confirmDiscard" },
                    onKeepReviewing = { calls += "keep" },
                    onTitleChange = { calls += "title:$it" }
                )
            )
        }
    }

    private fun text(id: Int) = context.getString(id)

    @Test
    fun showsTheFieldsTheChipsAndTheScene() {
        show(state)

        composeRule.onNodeWithText(text(R.string.memory_review_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Messages 120–160 · 41 messages · Profile Main").assertIsDisplayed()
        composeRule.onNodeWithText("The keeper's warning").assertIsDisplayed()
        composeRule.onNodeWithText("Mara met the keeper at dusk.").assertIsDisplayed()
        composeRule.onNodeWithText("lighthouse").assertIsDisplayed()
        composeRule.onNodeWithText("logbook").assertIsDisplayed()
    }

    @Test
    fun buttonsCallBack() {
        show(state)

        composeRule.onNodeWithText(text(R.string.memory_review_save)).performClick()
        composeRule.onNodeWithText(text(R.string.memory_review_discard)).performClick()

        assertEquals(listOf("save", "discard"), calls)
    }

    @Test
    fun titleEditsReachTheViewModel() {
        show(state)

        composeRule.onNode(hasSetTextAction() and hasText("The keeper's warning")).performTextReplacement("New")

        assertEquals(listOf("title:New"), calls)
    }

    @Test
    fun saveIsOffWhenTitleOrMemoryIsBlank() {
        show(state.copy(content = " "))

        composeRule.onNodeWithText(text(R.string.memory_review_save)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.memory_review_discard)).assertIsEnabled()
    }

    @Test
    fun aTrackerShowsItsNameAsHeadingWithTheTitleReadOnlyAndNoKeywords() {
        show(state.copy(title = "Relationship tracker (STMB SidePrompt)", trackerName = "Relationship tracker", titleLocked = true))

        composeRule.onNodeWithText(context.getString(R.string.memory_review_tracker_title, "Relationship tracker")).assertIsDisplayed()
        // Read-only: Compose gives the field no text input action.
        composeRule.onNode(hasSetTextAction() and hasText("Relationship tracker (STMB SidePrompt)")).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.memory_review_field_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.entry_keywords)).assertDoesNotExist()
    }

    @Test
    fun aTrackersDiscardDialogSaysOnlyTheUpdateIsLost() {
        show(state.copy(title = "Assess (STMB SidePrompt)", trackerName = "Assess", titleLocked = true, showDiscard = true))

        composeRule.onNodeWithText(text(R.string.memory_review_tracker_discard_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.memory_review_tracker_discard_message)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.memory_review_discard_message)).assertDoesNotExist()
    }

    @Test
    fun theDiscardDialogsButtonsCallBack() {
        show(state.copy(showDiscard = true))

        composeRule.onNode(isDialog()).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.memory_review_discard_message)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.lorebook_cancel)).performClick()
        composeRule.onNode(hasText(text(R.string.memory_review_discard)) and hasAnyAncestor(isDialog())).performClick()

        assertEquals(listOf("keep", "confirmDiscard"), calls)
    }

    @Test
    fun savingTurnsTheButtonsOff() {
        show(state.copy(busy = ReviewBusy.Saving))

        composeRule.onNodeWithText(text(R.string.memory_review_save)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.memory_review_discard)).assertIsNotEnabled()
    }
}
