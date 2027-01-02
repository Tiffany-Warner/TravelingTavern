package com.tiffles.travelingtavern.domain.usecase.memorybooks

import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerMemoryQuestionUseCaseTest {

    private val memoryBooks = FakeMemoryBooksRepository()
    private val lorebooks = FakeLorebookRepository()
    private val summaries = FakeSummariesRepository()
    private val answer = AnswerMemoryQuestionUseCase(memoryBooks, lorebooks, summaries)

    private val chat = MemoryChat("Mara.png", "Mara - 1", "Mara")
    private val needsLorebook = MemoryQuestion.NeedsLorebook(1, chat, missingBook = null, messages = 1..50, isManual = false)
    private val confirm = MemoryQuestion.ConfirmMemory(1, chat, 1..50, isLong = true, tokens = 9000, profile = null, isWaiting = false)

    private val unfinished = MemoryQuestion.UnfinishedSummary(1, chat, SummaryKind.Arc, "Harbor", "Mara memories", isUnsure = false)

    @Test
    fun `a picked lorebook is set as the chat's, then the memory is made from the messages that were due`() = runTest {
        assertTrue(answer(needsLorebook, MemoryAnswer.Lorebook("Harbor")).isSuccess)

        assertEquals(listOf(Triple("Mara.png", "Mara - 1", "Harbor")), lorebooks.chatLorebookChanges)
        assertEquals(listOf(1L to MemoryAnswer.Lorebook("Harbor")), memoryBooks.questionAnswers)
        assertEquals(listOf<Pair<Int?, Int?>>(1 to 50), memoryBooks.made)
    }

    @Test
    fun `in Manual mode the chat keeps its own lorebook`() = runTest {
        answer(needsLorebook.copy(isManual = true), MemoryAnswer.Lorebook("Harbor"))

        assertTrue(lorebooks.chatLorebookChanges.isEmpty())
        assertEquals(listOf<Pair<Int?, Int?>>(1 to 50), memoryBooks.made)
    }

    @Test
    fun `no memory is made when the question wasn't about messages`() = runTest {
        answer(needsLorebook.copy(messages = null), MemoryAnswer.Lorebook("Harbor"))

        assertTrue(memoryBooks.made.isEmpty())
    }

    @Test
    fun `when the lorebook can't be set, the question isn't answered and no memory is made`() = runTest {
        lorebooks.failure = LorebookFailure.Busy

        assertTrue(answer(needsLorebook, MemoryAnswer.Lorebook("Harbor")).isFailure)
        assertTrue(memoryBooks.questionAnswers.isEmpty())
        assertTrue(memoryBooks.made.isEmpty())
    }

    @Test
    fun `Make it anyway makes the memory, unless Memory Books is waiting to do it itself`() = runTest {
        answer(confirm, MemoryAnswer.Make)
        answer(confirm.copy(isWaiting = true), MemoryAnswer.Make)

        assertEquals(1, memoryBooks.made.size)
        assertEquals(2, memoryBooks.questionAnswers.size)
    }

    @Test
    fun `saving a cut-off summary starts nothing new and clears its unknown state`() = runTest {
        summaries.run.value = SummaryRun("Mara.png", "Mara - 1", SummaryKind.Arc, SummaryRunState.Unknown)
        answer(unfinished, MemoryAnswer.Later)
        assertEquals(SummaryRunState.Unknown, summaries.run.value?.state)

        answer(unfinished, MemoryAnswer.SaveSummary)
        assertNull(summaries.run.value)
        assertTrue(memoryBooks.made.isEmpty())
    }

    @Test
    fun `every other answer makes no memory`() = runTest {
        answer(needsLorebook, MemoryAnswer.Later)
        answer(confirm, MemoryAnswer.Later)
        answer(confirm, MemoryAnswer.FewerMessages)
        answer(MemoryQuestion.SuggestSummary(1, chat, SummaryKind.Arc, 6), MemoryAnswer.ChooseSources)
        answer(MemoryQuestion.ProgressPending(1, chat, 1..50, next = 51), MemoryAnswer.MoveOn)
        answer(MemoryQuestion.RollBackMemories(1, chat, count = 2), MemoryAnswer.DeleteAllNewer)

        assertTrue(memoryBooks.made.isEmpty())
    }

    @Test
    fun `when the answer couldn't be sent, no memory is made`() = runTest {
        memoryBooks.failure = MemoryBooksFailure.Failed

        assertTrue(answer(confirm, MemoryAnswer.Make).isFailure)
        assertTrue(memoryBooks.made.isEmpty())
    }
}
