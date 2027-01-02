package com.tiffles.travelingtavern.ui.characters.create.draft

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeCharacterDraftRepository
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeLastingSaves
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.FakeTokenCounter
import com.tiffles.travelingtavern.domain.FakeUnsavedCharacterRepository
import com.tiffles.travelingtavern.domain.memoryJob
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPart
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftResult
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import com.tiffles.travelingtavern.domain.usecase.characters.GetDraftBlockerUseCase
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterEvent
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.testTimeSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Draft with AI on the character form: [CharacterDrafter] in its ViewModel. */
@OptIn(ExperimentalCoroutinesApi::class)
class CharacterDraftingTest {

    private val repository = FakeCharacterRepository()
    private val unsaved = FakeUnsavedCharacterRepository()
    private val drafts = FakeCharacterDraftRepository()
    private val connections = FakeApiConnectionRepository()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val summaries = FakeSummariesRepository()
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(card: CharacterCard = CharacterCard()) = CreateCharacterViewModel(
        repository, FakeTokenCounter(), unsaved, FakeLorebookRepository(), FakeLastingSaves(), FakePageRepository(), drafts,
        GetDraftBlockerUseCase(connections, memoryBooks, summaries), testTimeSource, SavedStateHandle()
    ).also {
        runCurrent()
        if (card != CharacterCard()) it.update(card)
    }

    private val CreateCharacterViewModel.draft get() = uiState.value.draft
    private val CreateCharacterViewModel.step get() = draft.step
    private val CreateCharacterViewModel.asking get() = step as DraftStep.Asking
    private val CreateCharacterViewModel.choosing get() = step as DraftStep.Choosing

    /** A sheet with an idea whose Draft was tapped. */
    private fun TestScope.writing(card: CharacterCard = CharacterCard()) = viewModel(card).also {
        it.openDraft()
        it.drafter.setIdea("A baker.")
        it.drafter.draft()
        runCurrent()
    }

    private fun TestScope.answer(text: String, cutOff: Boolean = false) = answer(DraftResult.Written(text, cutOff))

    private fun TestScope.answer(result: DraftResult) {
        drafts.answers.last().complete(result)
        runCurrent()
    }

    private val twoParts = "## Name\nWren\n## Description\nBakes.\n## Scenario\nA shop."

    @Test
    fun `parts that already have text start unticked, and the usual empty ones ticked`() = runTest(dispatcher) {
        val vm = viewModel(CharacterCard(description = "Mine."))
        vm.openDraft()
        assertEquals(setOf(DraftPart.FirstMessage, DraftPart.Scenario), vm.draft.ticked)

        // A choice made by hand stays when the sheet is opened again.
        vm.drafter.tick(DraftPart.Description, true)
        vm.back()
        assertNull(vm.step)
        vm.openDraft()
        assertTrue(DraftPart.Description in vm.draft.ticked)
    }

    @Test
    fun `greetings the app can't read are not offered`() {
        assertFalse(DraftPart.OtherGreeting in DraftUiState.choicesFor(CharacterCard(otherGreetings = null)))
        assertTrue(DraftPart.OtherGreeting in DraftUiState.choicesFor(CharacterCard()))
    }

    @Test
    fun `Draft needs something to write from and a part to write`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.openDraft()
        fun canDraft() = vm.draft.canDraft(vm.uiState.value.form)
        assertFalse(canDraft())
        vm.drafter.draft()
        runCurrent()
        assertTrue(drafts.prompts.isEmpty())

        vm.drafter.setIdea("A baker.")
        assertTrue(canDraft())
        DraftPart.choices.forEach { vm.drafter.tick(it, false) }
        assertFalse(canDraft())
    }

    @Test
    fun `Draft is off without an AI, during a reply and while Memory Books works`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.openDraft()
        vm.drafter.setIdea("A baker.")
        fun assertBlocked(blocker: DraftBlocker?) {
            runCurrent()
            assertEquals(blocker, vm.draft.blocker)
            assertEquals(blocker == null, vm.draft.canDraft(vm.uiState.value.form))
        }
        connections.connection.value = mockk { every { connected } returns false }
        assertBlocked(DraftBlocker.NotConnected)
        vm.drafter.draft()
        runCurrent()
        assertTrue(drafts.prompts.isEmpty())
        connections.connection.value = mockk { every { connected } returns true }
        connections.generating.value = true
        assertBlocked(DraftBlocker.ReplyRunning)
        connections.generating.value = false
        memoryBooks.jobs.value = listOf(memoryJob())
        assertBlocked(DraftBlocker.MemoryBooksWorking)
        memoryBooks.jobs.value = emptyList()
        assertBlocked(null)
    }

    @Test
    fun `tapping Draft twice sends one request`() = runTest(dispatcher) {
        val vm = writing()
        vm.drafter.draft()
        vm.openDraft()
        runCurrent()
        assertTrue(vm.step is DraftStep.Writing)
        assertEquals(1, drafts.prompts.size)
    }

    @Test
    fun `Use puts only the parts that are on into the form, without saving the character`() = runTest(dispatcher) {
        val vm = writing(CharacterCard(firstMessage = "Mine.", otherGreetings = listOf("Rain.")))
        answer("$twoParts\n## Other greeting\nSnow.")
        // Not asked for.
        assertEquals(listOf(DraftPart.Name, DraftPart.Description, DraftPart.Scenario), vm.choosing.texts.map { it.part })
        vm.drafter.keep(2, false)
        vm.drafter.use()

        assertNull(vm.step)
        assertEquals(CharacterCard(name = "Wren", description = "Bakes.", firstMessage = "Mine.", otherGreetings = listOf("Rain.")), vm.uiState.value.form)
        assertTrue(repository.createdCharacters.isEmpty())
    }

    @Test
    fun `a new greeting is added and a name that is there stays`() = runTest(dispatcher) {
        val vm = viewModel(CharacterCard(name = "Mine", otherGreetings = listOf("Rain.")))
        vm.openDraft()
        vm.drafter.tick(DraftPart.OtherGreeting, true)
        vm.drafter.draft()
        runCurrent()
        answer("## Name\nWren\n## Other greeting\nSnow.\n## Other greeting\nFog.")
        vm.drafter.use()
        assertEquals("Mine", vm.uiState.value.form.name)
        assertEquals(listOf("Rain.", "Snow.", "Fog."), vm.uiState.value.form.otherGreetings)
    }

    @Test
    fun `Use with every part turned off asks to discard, and Discard keeps the idea`() = runTest(dispatcher) {
        val vm = writing()
        answer(twoParts)
        repeat(3) { vm.drafter.keep(it, false) }
        vm.drafter.use()
        assertEquals(DraftQuestion.Discard, vm.draft.question)
        vm.drafter.ask(null)
        assertTrue(vm.step is DraftStep.Choosing)

        vm.back()
        assertEquals(DraftQuestion.Discard, vm.draft.question)
        vm.drafter.discard()
        assertNull(vm.step)
        assertNull(vm.draft.question)
        assertEquals(CharacterCard(), vm.uiState.value.form)
        assertEquals("A baker.", vm.draft.idea)
    }

    @Test
    fun `Stop and Back end the request, and a late answer is ignored`() = runTest(dispatcher) {
        listOf<(CreateCharacterViewModel) -> Unit>({ it.drafter.stop() }, { it.back() }).forEachIndexed { index, stop ->
            val vm = writing()
            stop(vm)
            assertNull(vm.asking.failure)
            answer(twoParts)
            assertEquals(DraftStep.Asking(), vm.step)
            assertEquals(index + 1, drafts.stopped)
        }
    }

    @Test
    fun `an answer that arrives at the same moment as Stop is ignored`() = runTest(dispatcher) {
        val vm = writing()
        drafts.answers.last().complete(DraftResult.Written(twoParts, cutOff = false))
        vm.drafter.stop()
        runCurrent()
        assertEquals(DraftStep.Asking(), vm.step)
    }

    @Test
    fun `after 3 minutes the text changes and after 10 the app gives up`() = runTest(dispatcher) {
        val vm = writing()
        advanceTimeBy(3.minutes - 1.seconds)
        assertFalse((vm.step as DraftStep.Writing).takingLong)
        advanceTimeBy(2.seconds)
        assertTrue((vm.step as DraftStep.Writing).takingLong)
        advanceTimeBy(7.minutes - 2.seconds)
        assertTrue(vm.step is DraftStep.Writing)
        advanceTimeBy(2.seconds)
        assertEquals(DraftFailureCause.TimedOut, vm.asking.failure?.cause)
        assertEquals(1, drafts.stopped)
        advanceTimeBy(20.minutes)
        assertEquals(1, drafts.prompts.size)
    }

    @Test
    fun `each failure is shown on the sheet, and none sends again by itself`() = runTest(dispatcher) {
        DraftFailureCause.entries.forEachIndexed { index, cause ->
            val vm = writing()
            answer(DraftResult.Failed(DraftFailure(cause, "words")))
            advanceTimeBy(1.minutes)
            assertEquals(DraftFailure(cause, "words"), vm.asking.failure)
            assertEquals("A baker.", vm.draft.idea)
            assertEquals(index + 1, drafts.prompts.size)
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun `an answer with only thinking shows a failure, and a request that was never sent shows none`() = runTest(dispatcher) {
        val empty = writing()
        answer("<think>hm</think>")
        assertEquals(DraftFailureCause.NoRoomLeft, empty.asking.failure?.cause)
        val notSent = writing()
        answer(DraftResult.NotSent)
        assertEquals(DraftStep.Asking(), notSent.step)
    }

    @Test
    fun `an answer that can't be split into parts is shown as one text`() = runTest(dispatcher) {
        val vm = writing()
        answer("[CHAR] bakes.", cutOff = true)
        assertEquals(DraftStep.Raw("{{char}} bakes.", cutOff = true), vm.step)
        vm.back()
        assertEquals(DraftQuestion.Discard, vm.draft.question)
    }

    @Test
    fun `Write again keeps the old drafts until new ones are there`() = runTest(dispatcher) {
        val vm = writing()
        answer(twoParts)
        vm.drafter.keep(1, false)
        val old = vm.choosing
        vm.drafter.ask(DraftQuestion.WriteAgain)
        assertEquals(1, drafts.prompts.size)
        vm.drafter.writeAgain()
        runCurrent()
        assertNull(vm.draft.question)
        assertEquals(2, drafts.prompts.size)
        assertEquals(drafts.prompts[0], drafts.prompts[1])
        assertEquals(old, vm.draft.result)

        vm.drafter.stop()
        assertEquals(old, vm.step)

        vm.drafter.writeAgain()
        runCurrent()
        answer(DraftResult.Failed(DraftFailure(DraftFailureCause.ServiceDown)))
        assertEquals(old.copy(failure = DraftFailure(DraftFailureCause.ServiceDown)), vm.step)

        vm.drafter.writeAgain()
        runCurrent()
        answer("## Description\nNew.")
        assertEquals("New.", vm.choosing.texts.single().text)
        assertNull(vm.choosing.failure)
    }

    @Test
    fun `Write again during a reply sends nothing and says why, until the reply ends`() = runTest(dispatcher) {
        val vm = writing()
        answer(twoParts)
        connections.generating.value = true
        runCurrent()
        vm.drafter.writeAgain()
        runCurrent()
        assertEquals(DraftFailureCause.ReplyRunning, vm.choosing.failure?.cause)
        assertEquals(1, drafts.prompts.size)

        // Once the reply is done, the line about it goes; another failure stays.
        connections.generating.value = false
        runCurrent()
        assertNull(vm.choosing.failure)
        vm.drafter.writeAgain()
        runCurrent()
        answer(DraftResult.Failed(DraftFailure(DraftFailureCause.ServiceDown)))
        connections.generating.value = true
        runCurrent()
        connections.generating.value = false
        runCurrent()
        assertEquals(DraftFailureCause.ServiceDown, vm.choosing.failure?.cause)
    }

    @Test
    fun `drafted texts get their token counts, a name doesn't`() = runTest(dispatcher) {
        val vm = writing()
        answer(twoParts)
        assertEquals(mapOf("Bakes." to 5, "A shop." to 5), vm.draft.counts)
    }

    @Test
    fun `leaving the screen stops the request`() = runTest(dispatcher) {
        val vm = writing()
        vm.viewModelScope.cancel()
        runCurrent()
        assertEquals(1, drafts.stopped)
    }

    @Test
    fun `an idea alone is kept with an unsaved character, and comes back`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.openDraft()
        vm.drafter.setIdea("A baker.")
        vm.back()
        advanceTimeBy(2.seconds)
        assertEquals(NewCharacter(CharacterCard(), idea = "A baker."), unsaved.kept)

        val again = viewModel()
        assertEquals("A baker.", again.uiState.value.kept?.idea)
        again.continueKept()
        assertEquals("A baker.", again.draft.idea)
    }

    @Test
    fun `the sheet doesn't open while the character is being saved`() = runTest(dispatcher) {
        repository.createGate = CompletableDeferred()
        val vm = viewModel(CharacterCard(name = "Ash"))
        vm.save()
        runCurrent()
        vm.openDraft()
        assertNull(vm.step)
    }

    @Test
    fun `Back over the sheet doesn't leave the form`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = mutableListOf<CreateCharacterEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.collect { events += it } }
        vm.openDraft()
        vm.back()
        assertTrue(events.isEmpty())
        vm.back()
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
    }
}
