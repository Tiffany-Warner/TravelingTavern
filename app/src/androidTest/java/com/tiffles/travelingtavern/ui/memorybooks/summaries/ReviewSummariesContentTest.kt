package com.tiffles.travelingtavern.ui.memorybooks.summaries

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.components.KeywordDraft
import com.tiffles.travelingtavern.ui.memorybooks.summaries.components.SummaryCardEvents
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReviewSummariesContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()

    private fun card(index: Int) = SummaryDraft(
        index = index,
        title = "Title $index",
        content = "Text $index",
        keywords = KeywordDraft(keywords = listOf("word$index")),
        keep = true,
        sources = listOf("[00$index] - A memory", "[01$index] - Another")
    )

    private val state = ReviewSummariesUiState.Reviewing(
        previewId = 1, tier = "Arc", kind = SummaryKind.Arc, choices = true, saved = 0, leftOver = 0, cards = listOf(card(0), card(1))
    )

    private fun show(uiState: ReviewSummariesUiState) = composeRule.setContent {
        TravelingTavernTheme {
            ReviewSummariesContent(
                uiState = uiState,
                actions = ReviewSummariesActions(
                    onBack = { calls += "back" },
                    cardEvents = { index ->
                        SummaryCardEvents(
                            onTitleChange = { calls += "title$index:$it" },
                            onContentChange = { calls += "content$index:$it" },
                            onOpenText = { calls += "open$index" },
                            onKeepChange = { calls += "keep$index:$it" }
                        )
                    },
                    onSave = { calls += "save" },
                    onTryAgain = { calls += "tryAgain" },
                    onConfirmTryAgain = { calls += "confirmTryAgain" },
                    onConfirmDiscard = { calls += "confirmDiscard" },
                    onKeepReviewing = { calls += "keepReviewing" }
                )
            )
        }
    }

    private fun text(id: Int) = context.getString(id)
    private fun plural(id: Int, count: Int) = context.resources.getQuantityString(id, count, count)
    private fun assertAbsent(text: String) {
        composeRule.onAllNodesWithText(text).assertCountEquals(0)
    }

    @Test
    fun severalCards_eachWithItsPlaceFieldsAndChoice_andOnlyTryAgainAsksTheModel() {
        show(state)

        // Everything is kept: only Try again asks the model.
        composeRule.onNodeWithText(plural(R.plurals.summary_review_try_again_note, 2)).assertIsDisplayed()
        assertAbsent(text(R.string.summary_review_save_again_note))
        assertAbsent(text(R.string.summary_review_save_keywords_note))
        for (index in 0..1) {
            composeRule.onNodeWithText("Arc ${index + 1} of 2").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Title $index").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Text $index").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("word$index").performScrollTo().assertIsDisplayed()
        }
        composeRule.onAllNodesWithText(text(R.string.summary_review_keep)).onFirst().assertIsSelected()
        assertAbsent(plural(R.plurals.summary_review_saved, 1))
    }

    @Test
    fun oneCard_hasNoNumber() {
        show(state.copy(cards = listOf(card(0))))

        composeRule.onNodeWithText("Arc").assertIsDisplayed()
        composeRule.onNodeWithText(plural(R.plurals.summary_review_try_again_note, 1)).assertIsDisplayed()
    }

    @Test
    fun theSourcesOpenToTheirTitles() {
        show(state.copy(cards = listOf(card(0))))
        assertAbsent("[000] - A memory")

        composeRule.onNodeWithText("Made from 2 memories").performScrollTo().performClick()

        composeRule.onNodeWithText("[000] - A memory").performScrollTo().assertIsDisplayed()
    }

    /** One card per entry of [made]: a summary of [kind] made from that many. */
    private fun madeFrom(kind: SummaryKind?, vararg made: Int) = state.copy(
        tier = kind?.name ?: "Bogen",
        kind = kind,
        cards = made.mapIndexed { index, count -> card(index).copy(sources = List(count) { "[$it]" }) }
    )

    private fun hasClickLabel(label: String) = SemanticsMatcher("click label is $label") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

    private fun showsSources(state: ReviewSummariesUiState, vararg lines: Pair<String, String>) {
        show(state)
        lines.forEach { (line, noun) ->
            val row = composeRule.onNodeWithText(line).performScrollTo()
            row.assert(hasClickLabel("Show the $noun")).performClick()
            row.assert(hasClickLabel("Hide the $noun"))
        }
    }

    @Test
    fun anArc_isMadeFromMemories() =
        showsSources(madeFrom(SummaryKind.Arc, 1, 5), "Made from 1 memory" to "memory", "Made from 5 memories" to "memories")

    @Test
    fun aChapter_isMadeFromArcs() =
        showsSources(madeFrom(SummaryKind.Chapter, 1, 3), "Made from 1 Arc" to "Arc", "Made from 3 Arcs" to "Arcs")

    @Test
    fun aBook_isMadeFromChapters() = showsSources(madeFrom(SummaryKind.Book, 2), "Made from 2 Chapters" to "Chapters")

    @Test
    fun anUnknownKind_isMadeFromEntries() =
        showsSources(madeFrom(null, 1, 2), "Made from 1 entry" to "entry", "Made from 2 entries" to "entries")

    @Test
    fun theOtherLinesNameTheArcsOfAChapterToo() {
        show(madeFrom(SummaryKind.Chapter, 2).copy(choices = false, showDiscard = true))

        composeRule.onNodeWithText("Memory Books can't tell which Arcs belong to which summary, so they're saved together.").assertExists()
        composeRule.onNodeWithText("Its Arcs stay as they are.", substring = true).assertIsDisplayed()
    }

    @Test
    fun wholeRoundOnly_noChoicesNoSources_andSaveAll() {
        show(state.copy(choices = false))

        composeRule.onNodeWithText(context.getString(R.string.summary_review_unclear, "memories")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.summary_review_save_all)).assertIsEnabled()
        assertAbsent(text(R.string.summary_review_keep))
        assertAbsent(text(R.string.summary_review_write_again))
        assertAbsent("Made from 2 memories")
    }

    @Test
    fun writeAgainAndTheTextCallBackWithTheirCard() {
        show(state)

        composeRule.onAllNodesWithText(text(R.string.summary_review_write_again)).onLast().performScrollTo().performClick()
        composeRule.onNodeWithText("Text 1").performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Title 0")).performScrollTo().performTextReplacement("New")

        assertEquals(listOf("keep1:false", "open1", "title0:New"), calls)
    }

    @Test
    fun theButtonsCallBack() {
        show(state)

        composeRule.onNodeWithText(text(R.string.summary_review_try_again)).performClick()
        composeRule.onNodeWithText(text(R.string.memory_review_discard)).performClick()
        composeRule.onNodeWithText(text(R.string.memory_review_save)).performClick()

        assertEquals(listOf("tryAgain", "back", "save"), calls)
    }

    @Test
    fun writeAgainAndMissingKeywords_saySavingAsksTheModel() {
        show(state.copy(cards = listOf(card(0).copy(keywords = KeywordDraft()), card(1).copy(keep = false))))

        composeRule.onNodeWithText(text(R.string.summary_review_save_again_note)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.summary_review_save_keywords_note)).assertIsDisplayed()
    }

    @Test
    fun leftOverMemories_saySavingAsksTheModel_andTheSavedCountShows() {
        show(state.copy(leftOver = 1, saved = 2))

        composeRule.onNodeWithText(text(R.string.summary_review_save_again_note)).assertIsDisplayed()
        composeRule.onNodeWithText(plural(R.plurals.summary_review_saved, 2)).assertIsDisplayed()
    }

    @Test
    fun emptyFields_showTheirErrorsAndSaveIsOff() {
        show(state.copy(cards = listOf(card(0).copy(title = "", content = " "))))

        composeRule.onNodeWithText(text(R.string.summary_review_title_empty)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.summary_review_text_empty)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.memory_review_save)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.summary_review_try_again)).assertIsEnabled()
    }

    @Test
    fun whileAnAnswerIsOnItsWayTheButtonsAreOff() {
        show(state.copy(busy = true))

        composeRule.onNodeWithText(text(R.string.memory_review_save)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.summary_review_try_again)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.memory_review_discard)).assertIsNotEnabled()
    }

    @Test
    fun theOpenTextIsEditedFullScreen_andDoneGoesBack() {
        show(state.copy(editing = 1))

        composeRule.onNodeWithText("Arc 2 of 2").assertIsDisplayed()
        assertAbsent(text(R.string.memory_review_save))
        composeRule.onNode(hasSetTextAction() and hasText("Text 1")).performTextReplacement("Longer")
        composeRule.onNodeWithText(text(R.string.form_done)).performClick()

        assertEquals(listOf("content1:Longer", "back"), calls)
    }

    @Test
    fun theDiscardDialogAsks() {
        show(state.copy(showDiscard = true))

        composeRule.onNodeWithText(plural(R.plurals.summary_review_discard_title, 2)).assertIsDisplayed()
        assertAbsent(plural(R.plurals.summary_review_discard_saved, 2))
        composeRule.onNode(hasText(text(R.string.memory_review_discard)) and hasAnyAncestor(isDialog())).performClick()
        composeRule.onNode(hasText(text(R.string.lorebook_cancel)) and hasAnyAncestor(isDialog())).performClick()

        assertEquals(listOf("confirmDiscard", "keepReviewing"), calls)
    }

    @Test
    fun theTryAgainDialogAsks() {
        show(state.copy(showTryAgain = true))

        composeRule.onNodeWithText(text(R.string.summary_review_try_again_title)).assertIsDisplayed()
        composeRule.onNodeWithText(plural(R.plurals.summary_review_try_again_message, 2)).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.summary_review_try_again)) and hasAnyAncestor(isDialog())).performClick()
        composeRule.onNode(hasText(text(R.string.lorebook_cancel)) and hasAnyAncestor(isDialog())).performClick()

        assertEquals(listOf("confirmTryAgain", "keepReviewing"), calls)
    }

    @Test
    fun inALaterRoundTheDialogSaysWhatStays() {
        show(state.copy(showDiscard = true, saved = 2))

        composeRule.onNodeWithText(plural(R.plurals.summary_review_discard_saved, 2)).assertIsDisplayed()
    }
}
