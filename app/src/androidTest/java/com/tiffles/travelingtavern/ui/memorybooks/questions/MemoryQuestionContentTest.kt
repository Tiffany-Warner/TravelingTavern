package com.tiffles.travelingtavern.ui.memorybooks.questions

import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.memorybooks.questions.components.RollBackMemoriesDialog
import com.tiffles.travelingtavern.ui.memorybooks.questions.components.RollBackSummariesDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryQuestionContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val answers = mutableListOf<MemoryAnswer>()
    private val newNames = mutableListOf<String>()
    private val summaries = mutableListOf<SummaryKind>()
    private var laters = 0
    private var fewer = 0

    private val actions = MemoryQuestionActions(
        onAnswer = { answers += it },
        onLater = { laters++ },
        onNewLorebook = { newNames += it },
        onChooseMessages = { fewer++ },
        onMakeSummary = { summaries += it }
    )

    private val chat = MemoryChat("wren.png", "Wren - 1", "Wren")
    private val needsLorebook = MemoryQuestion.NeedsLorebook(1, chat, missingBook = null, messages = 1..50, isManual = false)
    private val long = MemoryQuestion.ConfirmMemory(1, chat, 51..210, isLong = true, tokens = 42000, profile = "Local", isWaiting = false)

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private fun lorebooks(vararg names: String) = names.map { LorebookCard(Lorebook(it, 3, false, emptyList(), emptyList()), emptyList()) }

    private fun show(state: MemoryQuestionUiState, actions: MemoryQuestionActions = this.actions) = composeRule.setContent {
        TravelingTavernTheme {
            when (val question = state.question) {
                is MemoryQuestion.RollBackMemories -> RollBackMemoriesDialog(question, state, actions)
                is MemoryQuestion.RollBackSummaries -> RollBackSummariesDialog(question, state, actions)
                else -> Surface { MemoryQuestionSheetContent(state, actions) }
            }
        }
    }

    @Test
    fun noLorebook_suggestsAFreeName_andNotNowIsThere() {
        show(MemoryQuestionUiState(needsLorebook, lorebooks = lorebooks("Wren memories")))

        composeRule.onNodeWithText(text(R.string.memory_question_lorebook_title, "Wren")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.memory_question_new_line, "Wren memories 2")).performClick()
        composeRule.onNodeWithText(text(R.string.memory_question_not_now)).performClick()
        composeRule.onAllNodesWithText(text(R.string.memory_question_try_again)).assertCountEquals(0)

        assertEquals(listOf("Wren memories 2"), newNames)
        assertEquals(1, laters)
    }

    @Test
    fun aLorebookThatIsGone_isNamed_withTryAgain() {
        show(MemoryQuestionUiState(needsLorebook.copy(missingBook = "Harbor"), lorebooks = emptyList()))

        composeRule.onNodeWithText(text(R.string.memory_question_missing_title, "Harbor")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.memory_question_try_again)).performClick()
        assertEquals(listOf<MemoryAnswer>(MemoryAnswer.LookAgain), answers)
    }

    @Test
    fun choosingALorebook_answersWithItsName() {
        show(MemoryQuestionUiState(needsLorebook, LorebookStep.Choose, lorebooks = lorebooks("Harbor", "Docks")))

        composeRule.onNodeWithText("Docks").performClick()
        assertEquals(listOf<MemoryAnswer>(MemoryAnswer.Lorebook("Docks")), answers)
    }

    @Test
    fun aLongMemory_canBeMadeAnyway_orWithFewerMessages() {
        show(MemoryQuestionUiState(long))

        composeRule.onNodeWithText(text(R.string.memory_question_make_anyway)).performClick()
        composeRule.onNodeWithText(text(R.string.memory_question_fewer)).performClick()
        assertEquals(listOf<MemoryAnswer>(MemoryAnswer.Make), answers)
        assertEquals(1, fewer)
    }

    @Test
    fun withoutChoosingMessages_thatButtonIsAway() {
        show(MemoryQuestionUiState(long), actions.copy(onChooseMessages = null))
        composeRule.onAllNodesWithText(text(R.string.memory_question_fewer)).assertCountEquals(0)
    }

    @Test
    fun whileAnAnswerIsOnItsWay_nothingCanBeTapped_andAnErrorShows() {
        show(MemoryQuestionUiState(long, isWorking = true, error = MemoryQuestionError.Busy))

        composeRule.onNodeWithText(text(R.string.memory_question_make_anyway)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.memory_question_not_now)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.memory_question_busy)).assertIsDisplayed()
    }

    @Test
    fun enoughForAnArc_opensMakeASummary() {
        show(MemoryQuestionUiState(MemoryQuestion.SuggestSummary(1, chat, SummaryKind.Arc, 6)))

        composeRule.onNodeWithText("Choose", substring = true).performClick()
        assertEquals(listOf(SummaryKind.Arc), summaries)
        assertTrue(answers.isEmpty())
    }

    @Test
    fun aSavedMemoryInAChangedChat_movesOnOrKeepsThePlace() {
        show(MemoryQuestionUiState(MemoryQuestion.ProgressPending(1, chat, 1..50, next = 51)))

        composeRule.onNodeWithText(text(R.string.memory_question_progress_move, 51)).performClick()
        composeRule.onNodeWithText(text(R.string.memory_question_progress_keep)).performClick()
        assertEquals(listOf(MemoryAnswer.MoveOn, MemoryAnswer.KeepPlace), answers)
    }

    @Test
    fun aCutOffArc_canBeSaved_andIsNamedWithItsLorebook() {
        show(MemoryQuestionUiState(MemoryQuestion.UnfinishedSummary(1, chat, SummaryKind.Arc, "Act one", "Harbor", isUnsure = false)))

        composeRule.onNodeWithText(text(R.string.memory_question_unfinished_text, "Act one", "Harbor")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.memory_question_unfinished_save)).performClick()
        composeRule.onNodeWithText(text(R.string.memory_question_not_now)).performClick()
        assertEquals(listOf<MemoryAnswer>(MemoryAnswer.SaveSummary), answers)
        assertEquals(1, laters)
    }

    @Test
    fun anArcThatMayBeLost_canOnlyBeLookedAfter() {
        show(MemoryQuestionUiState(MemoryQuestion.UnfinishedSummary(1, chat, SummaryKind.Arc, "Act one", "Harbor", isUnsure = true)))

        composeRule.onAllNodesWithText(text(R.string.memory_question_unfinished_save)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.memory_question_unsure_forget)).performClick()
        assertEquals(listOf<MemoryAnswer>(MemoryAnswer.ForgetSummary), answers)
    }

    @Test
    fun deletingMemories_startsWithOnlyTheAffectedOnes() {
        show(MemoryQuestionUiState(MemoryQuestion.RollBackMemories(1, chat, count = 2)))

        val resources = context.resources
        composeRule.onNodeWithText(resources.getQuantityString(R.plurals.memory_question_delete_affected, 2, 2)).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.memory_question_delete_confirm)).performClick()
        composeRule.onNodeWithText(resources.getQuantityString(R.plurals.memory_question_delete_newer, 2)).performClick()
        composeRule.onNodeWithText(text(R.string.memory_question_delete_confirm)).performClick()
        composeRule.onNodeWithText(text(R.string.memory_question_delete_keep)).performClick()

        assertEquals(listOf(MemoryAnswer.DeleteAffected, MemoryAnswer.DeleteAllNewer), answers)
        assertEquals(1, laters)
    }

    @Test
    fun deletingSummaries_namesThem() {
        show(MemoryQuestionUiState(MemoryQuestion.RollBackSummaries(1, chat, listOf("Two lanterns"))))

        composeRule.onNodeWithText("Two lanterns").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.memory_question_delete_confirm)).performClick()
        assertEquals(listOf<MemoryAnswer>(MemoryAnswer.DeleteSummaries), answers)
    }
}
