package com.tiffles.travelingtavern.ui.memorybooks.questions

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.usecase.lorebooks.CreateLorebookUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.LorebookNameCheck
import com.tiffles.travelingtavern.domain.usecase.memorybooks.AnswerMemoryQuestionUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MemoryQuestionViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val lorebooks = FakeLorebookRepository().apply { this.lorebooks.value = emptyList() }

    private val chat = MemoryChat("Mara.png", "Mara - 1", "Mara")
    private val needsLorebook = MemoryQuestion.NeedsLorebook(1, chat, missingBook = null, messages = 1..50, isManual = false)
    private val rollBack = MemoryQuestion.RollBackMemories(2, chat, count = 2)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(question: MemoryQuestion? = null): MemoryQuestionViewModel {
        memoryBooks.question.value = question
        return MemoryQuestionViewModel(
            SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to "Mara.png")),
            memoryBooks,
            GetLorebooksUseCase(lorebooks, FakeCharacterRepository()),
            AnswerMemoryQuestionUseCase(memoryBooks, lorebooks, FakeSummariesRepository()),
            CreateLorebookUseCase(lorebooks)
        )
    }

    @Test
    fun `only a question about this character's chat is asked`() = runTest(dispatcher) {
        val vm = viewModel(rollBack.copy(chat = chat.copy(characterId = "Kenji.png")))
        assertNull(vm.uiState.value)
        memoryBooks.question.value = rollBack
        assertEquals(rollBack, vm.uiState.value?.question)
    }

    @Test
    fun `a new lorebook is created, becomes the chat's, and the memory is made`() = runTest(dispatcher) {
        val vm = viewModel(needsLorebook)
        vm.startNewLorebook("Mara memories")
        assertEquals(LorebookStep.New, vm.uiState.value?.step)
        vm.setLorebookName("Harbor days")
        vm.create()

        assertEquals(listOf("Harbor days"), lorebooks.created)
        assertEquals(listOf(Triple("Mara.png", "Mara - 1", "Harbor days")), lorebooks.chatLorebookChanges)
        assertEquals(1, memoryBooks.made.size)
        assertNull(vm.uiState.value)
    }

    @Test
    fun `when a new lorebook was created but couldn't be used, the list of lorebooks opens`() = runTest(dispatcher) {
        val vm = viewModel(needsLorebook)
        memoryBooks.failure = MemoryBooksFailure.Failed
        vm.startNewLorebook("Mara memories")
        vm.create()

        assertEquals(listOf("Mara memories"), lorebooks.created)
        assertEquals(LorebookStep.Choose, vm.uiState.value?.step)
        assertEquals(MemoryQuestionError.Failed, vm.uiState.value?.error)
        assertEquals(false, vm.uiState.value?.isWorking)
    }

    @Test
    fun `a name taken meanwhile is said at the field`() = runTest(dispatcher) {
        val vm = viewModel(needsLorebook)
        vm.startNewLorebook("Mara memories")
        lorebooks.failure = LorebookFailure.NameTaken
        vm.create()

        assertEquals(LorebookNameCheck.Taken, vm.uiState.value?.create?.check)
        assertTrue(memoryBooks.questionAnswers.isEmpty())
    }

    @Test
    fun `a second answer waits for the first, and can be given again after a failure`() = runTest(dispatcher) {
        val vm = viewModel(rollBack)
        memoryBooks.gate = CompletableDeferred()
        memoryBooks.failure = MemoryBooksFailure.Busy
        vm.answer(MemoryAnswer.DeleteAffected)
        vm.answer(MemoryAnswer.DeleteAllNewer)
        assertTrue(vm.uiState.value!!.isWorking)
        memoryBooks.gate!!.complete(Unit)

        assertEquals(listOf(2L to MemoryAnswer.DeleteAffected), memoryBooks.questionAnswers)
        assertEquals(MemoryQuestionError.Busy, vm.uiState.value?.error)
        assertFalse(vm.uiState.value!!.isWorking)

        memoryBooks.failure = null
        vm.answer(MemoryAnswer.DeleteAffected)
        assertNull(vm.uiState.value)
    }

    @Test
    fun `Not now closes the question at once, and it returns when the answer couldn't be sent`() = runTest(dispatcher) {
        val vm = viewModel(rollBack)
        memoryBooks.gate = CompletableDeferred()
        memoryBooks.failure = MemoryBooksFailure.Failed
        vm.later()
        assertNull(vm.uiState.value)
        memoryBooks.gate!!.complete(Unit)

        assertEquals(listOf(2L to MemoryAnswer.Later), memoryBooks.questionAnswers)
        assertEquals(MemoryQuestionError.Failed, vm.uiState.value?.error)
    }

    @Test
    fun `closing the sheet while an answer is being sent doesn't send a second answer`() = runTest(dispatcher) {
        val vm = viewModel(rollBack)
        memoryBooks.gate = CompletableDeferred()
        vm.answer(MemoryAnswer.DeleteAffected)
        vm.later()
        assertNull(vm.uiState.value)
        memoryBooks.gate!!.complete(Unit)

        assertEquals(listOf(2L to MemoryAnswer.DeleteAffected), memoryBooks.questionAnswers)
        assertNull(vm.uiState.value)
    }

    @Test
    fun `an answer that fails after the question has closed is still reported`() = runTest(dispatcher) {
        val vm = viewModel(rollBack)
        memoryBooks.gate = CompletableDeferred()
        memoryBooks.failure = MemoryBooksFailure.Failed
        vm.answer(MemoryAnswer.DeleteAffected)
        memoryBooks.question.value = null
        memoryBooks.gate!!.complete(Unit)

        assertEquals(MemoryQuestionError.Failed, vm.failures.first())
    }

    @Test
    fun `a new question starts at its first step`() = runTest(dispatcher) {
        val vm = viewModel(needsLorebook)
        vm.startChoosing()
        assertEquals(LorebookStep.Choose, vm.uiState.value?.step)
        memoryBooks.question.value = needsLorebook.copy(id = 9)
        assertEquals(LorebookStep.Question, vm.uiState.value?.step)
    }
}
