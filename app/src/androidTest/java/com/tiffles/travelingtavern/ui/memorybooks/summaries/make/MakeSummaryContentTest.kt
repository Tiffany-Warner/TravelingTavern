package com.tiffles.travelingtavern.ui.memorybooks.summaries.make

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySource
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MakeSummaryContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()

    private val memory = SummarySource(1, null, MemoryTitle("[001] - ", "The keeper", "", 1), 0, 40, "Mara - 1")
    private val otherMemory = SummarySource(2, null, MemoryTitle("[002] - ", "The other shore", "", 2), 0, 30, "Mara - 2")
    private val arc = SummarySource(8, SummaryKind.Arc, MemoryTitle("[ARC 001] - ", "Harbor City", "", 1), madeFrom = 5)

    private val arcState = MakeSummaryUiState.Ready(
        bookName = "Harbor", manual = false, kinds = listOf(SummaryKind.Arc, SummaryKind.Chapter), selected = SummaryKind.Arc,
        own = listOf(memory), others = listOf(otherMemory), ticked = setOf(1), mayBeOtherChats = false, minimum = 1,
        review = false, originalsOff = true, block = null
    )
    private val chapterState = arcState.copy(
        selected = SummaryKind.Chapter, own = listOf(arc), others = emptyList(), ticked = setOf(8), minimum = 5, block = MakeSummaryBlock.BelowMinimum(4)
    )

    private fun show(state: MakeSummaryUiState) = composeRule.setContent {
        TravelingTavernTheme {
            MakeSummaryContent(
                uiState = state,
                actions = MakeSummaryActions(
                    onRetry = { calls += "retry" },
                    onSelectKind = { calls += "kind $it" },
                    onTick = { uid, ticked -> calls += "tick $uid $ticked" },
                    onToggleAll = { calls += "all" },
                    onLowerMinimum = { calls += "lower" },
                    onReview = { calls += "review $it" },
                    onOriginalsOff = { calls += "off $it" },
                    onMake = { calls += "make" }
                )
            )
        }
    }

    private fun scrollTo(text: String) = composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    @Test
    fun anArcListsMemories_otherChatsApart_andMakes() {
        show(arcState)
        composeRule.onNodeWithText("An Arc sums up several memories.").assertIsDisplayed()
        composeRule.onNodeWithText("1 of 2 memories").assertIsDisplayed()
        composeRule.onNodeWithText("#1 The keeper").assertIsOn().performClick()
        scrollTo("#2 The other shore")
        composeRule.onNodeWithText(context.getString(R.string.make_summary_other_chats)).assertExists()
        composeRule.onNodeWithText("#2 The other shore").assertIsOff().performClick()
        composeRule.onNodeWithText("Sends 1 memory to the model Memory Books is set up with. This can take more than one request.").assertIsDisplayed()
        composeRule.onNodeWithText("Make an Arc").assertIsEnabled().performClick()
        assertEquals(listOf("tick 1 false", "tick 2 true", "make"), calls)
    }

    @Test
    fun chipsAndSelectAllReport() {
        show(arcState)
        composeRule.onNodeWithText("Chapter").performClick()
        composeRule.onNodeWithText(context.getString(R.string.make_summary_select_all)).performClick()
        assertEquals(listOf("kind Chapter", "all"), calls)
    }

    @Test
    fun belowTheMinimumOffersToLowerIt() {
        show(chapterState)
        composeRule.onNodeWithText("Memory Books wants at least 5 Arcs for a Chapter. This book has 1.").assertIsDisplayed()
        composeRule.onNodeWithText("Needs 4 more Arcs, or a lower minimum.").assertIsDisplayed()
        composeRule.onNodeWithText("Make a Chapter").assertIsNotEnabled()
        composeRule.onNodeWithText("Lower the minimum to 1").performClick()
        assertEquals(listOf("lower"), calls)
        scrollTo("Arc 1 Harbor City")
        composeRule.onNodeWithText("Made from 5 memories", substring = true).assertExists()
    }

    @Test
    fun nothingToMakeItFromHasNoButtonToLower() {
        show(chapterState.copy(own = emptyList(), ticked = emptySet(), block = MakeSummaryBlock.NoSources))
        composeRule.onNodeWithText("No Arcs yet. A Chapter is made from Arcs.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Lower the minimum", substring = true).assertCountEquals(0)
        composeRule.onNodeWithText("Make a Chapter").assertIsNotEnabled()
    }

    @Test
    fun aWaitingPopUpIsTheReason() {
        show(arcState.copy(block = MakeSummaryBlock.PopupWaiting))
        composeRule.onNodeWithText(context.getString(R.string.memories_make_popup_waiting)).assertIsDisplayed()
        composeRule.onNodeWithText("Make an Arc").assertIsNotEnabled()
    }

    @Test
    fun theSwitchesReport_andTheirInfoOpens() {
        show(arcState)
        scrollTo(context.getString(R.string.make_summary_originals))
        composeRule.onNodeWithText(context.getString(R.string.make_summary_review)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.make_summary_originals)).performTouchInput { click(centerRight - Offset(20f, 0f)) }
        assertEquals(listOf("review true", "off false"), calls)
        composeRule.onNodeWithContentDescription(context.getString(R.string.make_summary_originals_info)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.make_summary_originals_info_text)).assertIsDisplayed()
        assertEquals(2, calls.size)
    }

    @Test
    fun theKindsInfoHasALinePerChip() {
        show(arcState.copy(kinds = listOf(SummaryKind.Arc, SummaryKind.Chapter, SummaryKind.Book)))
        composeRule.onNodeWithContentDescription(context.getString(R.string.make_summary_kinds_info)).performClick()
        composeRule.onNodeWithText("Arc: sums up several memories").assertIsDisplayed()
        composeRule.onNodeWithText("Book: sums up several Chapters").assertIsDisplayed()
        composeRule.onAllNodesWithText("Legend: sums up several Books").assertCountEquals(0)
    }

    @Test
    fun aFailedReadOffersRetry() {
        show(MakeSummaryUiState.Failed)
        composeRule.onNodeWithText(context.getString(R.string.lorebook_retry)).performClick()
        assertEquals(listOf("retry"), calls)
    }
}
