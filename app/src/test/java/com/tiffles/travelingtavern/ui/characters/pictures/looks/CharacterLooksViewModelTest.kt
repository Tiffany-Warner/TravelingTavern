package com.tiffles.travelingtavern.ui.characters.pictures.looks

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeCharacterDraftRepository
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.FakePictureRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftResult
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import com.tiffles.travelingtavern.domain.usecase.characters.GetDraftBlockerUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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

@OptIn(ExperimentalCoroutinesApi::class)
class CharacterLooksViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val characters = FakeCharacterRepository().apply { card = CharacterCard(name = "Theo", description = "Theo has a beard.") }
    private val pictures = FakePictureRepository(PictureSettings(looks = mapOf("Theo.png" to "a beard")))
    private val drafts = FakeCharacterDraftRepository()
    private val connections = FakeApiConnectionRepository()
    private val page = FakePageRepository()
    private var closes = 0

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(handle: SavedStateHandle = handle()): CharacterLooksViewModel {
        val blocker = GetDraftBlockerUseCase(connections, FakeMemoryBooksRepository(), FakeSummariesRepository())
        val vm = CharacterLooksViewModel(handle, characters, pictures, drafts, testTimeSource, page, blocker)
        backgroundScope.launch { vm.closed.collect { closes++ } }
        runCurrent()
        return vm
    }

    private fun handle() = SavedStateHandle(mapOf(Routes.FullScreen.CharacterLooks.ARG_CHARACTER_ID to "Theo.png"))

    private val CharacterLooksViewModel.state get() = uiState.value

    private fun TestScope.type(vm: CharacterLooksViewModel, text: String) {
        vm.setText(text)
        runCurrent()
    }

    private fun TestScope.write(vm: CharacterLooksViewModel) {
        vm.writeForMe()
        runCurrent()
    }

    private fun TestScope.answer(result: DraftResult) {
        drafts.answers.last().complete(result)
        runCurrent()
    }

    @Test
    fun `the page starts with the saved Looks, saves a change once and closes`() = runTest(dispatcher) {
        val vm = viewModel()
        assertEquals("a beard", vm.state.text)
        assertFalse(vm.state.canSave)
        type(vm, " round glasses ")
        assertTrue(vm.state.canSave)
        pictures.gate = CompletableDeferred()
        vm.save()
        runCurrent()
        vm.back()
        type(vm, "too late")
        assertEquals(0, closes)
        pictures.gate?.complete(Unit)
        runCurrent()
        assertEquals("round glasses", pictures.settings.value?.looks?.get("Theo.png"))
        assertEquals(1, closes)
    }

    @Test
    fun `saving only spaces removes the character's Looks`() = runTest(dispatcher) {
        val vm = viewModel()
        type(vm, " ")
        vm.save()
        runCurrent()
        assertTrue(pictures.settings.value!!.looks.isEmpty())
        assertEquals(1, closes)
    }

    @Test
    fun `a save that failed says so and keeps the text`() = runTest(dispatcher) {
        pictures.change = PictureChange.Failed
        val vm = viewModel()
        type(vm, "round glasses")
        vm.save()
        runCurrent()
        assertEquals(PictureChange.Failed, vm.state.problem)
        assertEquals("round glasses", vm.state.text)
        assertTrue(vm.state.canSave)
        assertEquals(0, closes)
    }

    @Test
    fun `Back asks only with changes, and what is typed outlives Android closing the app`() = runTest(dispatcher) {
        val handle = handle()
        val vm = viewModel(handle)
        type(vm, "round glasses")
        vm.back()
        runCurrent()
        assertEquals(LooksDialog.Discard, vm.state.dialog)
        assertEquals(0, closes)
        val again = viewModel(handle)
        assertEquals("round glasses", again.state.text)
        again.discard()
        runCurrent()
        assertEquals(1, closes)
        viewModel().back()
        runCurrent()
        assertEquals(2, closes)
    }

    @Test
    fun `Write it for me needs a description`() = runTest(dispatcher) {
        characters.card = null
        val vm = viewModel()
        assertNull(vm.state.hasDescription)
        write(vm)
        characters.card = CharacterCard(name = "Theo", description = " ")
        page.pageReady.emit(Unit)
        runCurrent()
        assertEquals(false, vm.state.hasDescription)
        write(vm)
        assertTrue(drafts.prompts.isEmpty())
        characters.card = CharacterCard(name = "Theo", description = "A beard.")
        page.pageReady.emit(Unit)
        runCurrent()
        assertTrue(vm.state.canWrite)
    }

    @Test
    fun `when the character couldn't be read, tapping Write it for me again reads it again`() = runTest(dispatcher) {
        pictures.settings.value = PictureSettings()
        val card = characters.card
        characters.card = null
        val vm = viewModel()
        assertTrue(vm.state.canWrite)
        write(vm)
        assertEquals(DraftFailureCause.ConnectionLost, vm.state.failure?.cause)
        assertNull(vm.state.writing)
        assertTrue(drafts.prompts.isEmpty())
        characters.card = card
        write(vm)
        assertNull(vm.state.failure)
        assertTrue("Theo has a beard." in drafts.prompts.single().user)
    }

    @Test
    fun `Back asks about unsaved Looks that were restored, even while the page still loads`() = runTest(dispatcher) {
        listOf("Red hair", "").forEach { typed ->
            val handle = handle()
            pictures.settings.value = PictureSettings(looks = mapOf("Theo.png" to "a beard"))
            type(viewModel(handle), typed)
            pictures.settings.value = null
            val vm = viewModel(handle)
            assertTrue(vm.state.isLoading)
            vm.back()
            runCurrent()
            assertEquals(typed, LooksDialog.Discard, vm.state.dialog)
        }
        assertEquals(0, closes)
    }

    @Test
    fun `Write it for me asks before replacing a text, sends one request and doesn't save the answer`() = runTest(dispatcher) {
        val vm = viewModel()
        write(vm)
        assertEquals(LooksDialog.Replace, vm.state.dialog)
        assertTrue(drafts.prompts.isEmpty())
        vm.replace()
        runCurrent()
        assertNull(vm.state.dialog)
        vm.replace()
        runCurrent()
        write(vm)
        assertEquals(1, drafts.prompts.size)
        assertTrue("Theo has a beard." in drafts.prompts.single().user)
        type(vm, "too late")
        answer(DraftResult.Written("[CHAR] has a grey beard.", cutOff = false))
        assertEquals("Theo has a grey beard.", vm.state.text)
        assertNull(vm.state.writing)
        assertTrue(vm.state.canSave)
        assertEquals("a beard", pictures.settings.value?.looks?.get("Theo.png"))
    }

    @Test
    fun `Write it for me needs no question when the field is empty, and a failure leaves it empty`() = runTest(dispatcher) {
        pictures.settings.value = PictureSettings()
        val vm = viewModel()
        write(vm)
        answer(DraftResult.Failed(DraftFailure(DraftFailureCause.NoCredit)))
        assertEquals(DraftFailureCause.NoCredit, vm.state.failure?.cause)
        assertEquals("", vm.state.text)
        write(vm)
        assertNull(vm.state.failure)
        answer(DraftResult.Written("<think>Hm.", cutOff = false))
        assertEquals(DraftFailureCause.NoRoomLeft, vm.state.failure?.cause)
        write(vm)
        answer(DraftResult.Written("", cutOff = false))
        assertEquals(DraftFailureCause.Empty, vm.state.failure?.cause)
        write(vm)
        answer(DraftResult.NotSent)
        assertNull(vm.state.failure)
        assertEquals(4, drafts.prompts.size)
    }

    @Test
    fun `Stop and Back end the request and keep the text`() = runTest(dispatcher) {
        val vm = viewModel()
        repeat(2) { round ->
            write(vm)
            vm.replace()
            runCurrent()
            if (round == 0) vm.stop() else vm.back()
            runCurrent()
            assertNull(vm.state.writing)
            assertEquals(round + 1, drafts.stopped)
        }
        assertEquals("a beard", vm.state.text)
        assertEquals(0, closes)
    }

    @Test
    fun `a slow answer is said after 3 minutes and given up after 10`() = runTest(dispatcher) {
        pictures.settings.value = PictureSettings()
        val vm = viewModel()
        write(vm)
        advanceTimeBy(3.minutes + 1.seconds)
        assertEquals(LooksWriting(takingLong = true), vm.state.writing)
        advanceTimeBy(7.minutes)
        assertNull(vm.state.writing)
        assertEquals(DraftFailureCause.TimedOut, vm.state.failure?.cause)
    }

    @Test
    fun `Write it for me sends nothing while a reply is written, and that message goes when the reply ends`() = runTest(dispatcher) {
        val vm = viewModel()
        write(vm)
        connections.generating.value = true
        runCurrent()
        assertEquals(DraftBlocker.ReplyRunning, vm.state.blocker)
        vm.replace()
        runCurrent()
        assertEquals(DraftFailureCause.ReplyRunning, vm.state.failure?.cause)
        assertTrue(drafts.prompts.isEmpty())
        connections.generating.value = false
        runCurrent()
        assertNull(vm.state.failure)
    }
}
