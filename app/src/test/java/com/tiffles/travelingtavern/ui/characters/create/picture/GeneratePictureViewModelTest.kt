package com.tiffles.travelingtavern.ui.characters.create.picture

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeCharacterDraftRepository
import com.tiffles.travelingtavern.domain.FakeChatPictureRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeOwnPictureRepository
import com.tiffles.travelingtavern.domain.FakePictureRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftResult
import com.tiffles.travelingtavern.domain.model.pictures.OwnPicture
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureFailure
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureResult
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureWish
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.usecase.characters.GetDraftBlockerUseCase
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class GeneratePictureViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private fun profile(id: String, style: String) =
        PictureProfile(id, "Profile $id", PictureService.OpenRouter, PictureModel("m", "M", takesPortrait = true), style = style)

    private val profiles = FakePictureRepository(
        PictureSettings(profiles = listOf(profile("a", "ink"), profile("b", "oil")), defaultId = "a", keys = setOf(PictureService.OpenRouter))
    )
    private val chat = FakeChatPictureRepository()
    private val pictures = FakeOwnPictureRepository()
    private val drafts = FakeCharacterDraftRepository()
    private val events = mutableListOf<GeneratePictureEvent>()
    private val card = CharacterCard(name = "Theo", description = "Theo has a beard.")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(handle: SavedStateHandle = SavedStateHandle()): GeneratePictureViewModel {
        val blocker = GetDraftBlockerUseCase(FakeApiConnectionRepository(), FakeMemoryBooksRepository(), FakeSummariesRepository())
        val vm = GeneratePictureViewModel(handle, profiles, chat, pictures, drafts, testTimeSource, blocker)
        backgroundScope.launch { vm.events.collect { events += it } }
        runCurrent()
        return vm
    }

    private fun TestScope.opened(handle: SavedStateHandle = SavedStateHandle(), shows: String = "A baker") = viewModel(handle).also {
        it.open()
        it.setShows(shows)
        runCurrent()
    }

    private val GeneratePictureViewModel.state get() = uiState.value

    private fun TestScope.make(vm: GeneratePictureViewModel) {
        vm.make()
        runCurrent()
    }

    private fun TestScope.answer(result: OwnPictureResult) {
        pictures.answers.last().complete(result)
        runCurrent()
    }

    private fun TestScope.madeOne(vm: GeneratePictureViewModel) = OwnPicture(byteArrayOf(1)).also {
        make(vm)
        answer(OwnPictureResult.Made(it))
    }

    @Test
    fun `one tap sends one request, with the profile's art style unless the user typed another`() = runTest(dispatcher) {
        val vm = opened(shows = " A baker ")
        assertEquals("ink", vm.state.style)
        vm.pickProfile("b")
        runCurrent()
        assertEquals("oil", vm.state.style)
        vm.make()
        vm.make()
        runCurrent()
        assertEquals(listOf(OwnPictureWish("A baker", "oil", "b")), pictures.asked)
        answer(OwnPictureResult.NotMade(OwnPictureFailure.NotAsked))
        vm.setStyle("")
        vm.pickProfile("a")
        runCurrent()
        make(vm)
        assertEquals(OwnPictureWish("A baker", "", "a"), pictures.asked.last())
    }

    @Test
    fun `no picture is made without a text or a profile, or while the chat makes one`() = runTest(dispatcher) {
        val vm = opened(shows = " ")
        assertFalse(vm.state.canMake)
        vm.setShows("A baker")
        chat.isMaking.value = true
        runCurrent()
        assertTrue(vm.state.isBusy)
        make(vm)
        chat.isMaking.value = false
        profiles.settings.value = PictureSettings()
        runCurrent()
        make(vm)
        assertNull(vm.state.profile)
        assertTrue(pictures.asked.isEmpty())
    }

    @Test
    fun `only the newest five pictures are kept, and leaving the page drops them`() = runTest(dispatcher) {
        val vm = opened()
        val made = List(6) { madeOne(vm) }
        assertEquals(made.drop(1), vm.state.pictures)
        assertSame(made.last(), vm.state.shown)
        vm.next()
        vm.previous()
        runCurrent()
        assertSame(made[4], vm.state.shown)
        vm.next()
        runCurrent()
        assertSame(made.last(), vm.state.shown)
        vm.back()
        runCurrent()
        assertTrue(vm.state.isOpen)
        assertNull(vm.state.shown)
        vm.showPictures()
        runCurrent()
        assertSame(made.last(), vm.state.shown)
        vm.back()
        vm.back()
        vm.leave()
        runCurrent()
        assertFalse(vm.state.isOpen)
        assertTrue(vm.state.pictures.isEmpty())
        assertEquals("", vm.state.shows)
    }

    @Test
    fun `Back from the fields asks before it drops finished pictures`() = runTest(dispatcher) {
        val vm = opened()
        val made = madeOne(vm)
        vm.back()
        runCurrent()
        assertNull("from a picture to the fields", vm.state.dialog)
        vm.leave()
        vm.back()
        runCurrent()
        assertTrue(vm.state.isOpen)
        assertEquals(GeneratePictureDialog.LeavePictures, vm.state.dialog)
        vm.closeDialog()
        runCurrent()
        assertNull(vm.state.dialog)
        assertEquals(listOf(made), vm.state.pictures)
        assertEquals("A baker", vm.state.shows)
        vm.back()
        vm.leave()
        runCurrent()
        assertFalse(vm.state.isOpen)
        assertNull(vm.state.dialog)
    }

    @Test
    fun `Back doesn't ask when there is no finished picture or one was just used`() = runTest(dispatcher) {
        val vm = opened()
        make(vm)
        answer(OwnPictureResult.NotMade(OwnPictureFailure.NotAsked))
        vm.back()
        runCurrent()
        assertFalse(vm.state.isOpen)
        vm.open()
        vm.setShows("A baker")
        runCurrent()
        madeOne(vm)
        vm.use()
        runCurrent()
        assertTrue(events.last() is GeneratePictureEvent.Use)
        vm.close()
        runCurrent()
        assertFalse(vm.state.isOpen)
        assertNull(vm.state.dialog)
    }

    @Test
    fun `a failed picture doesn't remove the ones made before`() = runTest(dispatcher) {
        val vm = opened()
        val first = madeOne(vm)
        make(vm)
        val why = OwnPictureFailure.Refused("No credit", isMute = false)
        answer(OwnPictureResult.NotMade(why))
        assertEquals(why, vm.state.failure)
        assertNull(vm.state.index)
        assertEquals(listOf(first), vm.state.pictures)
        vm.back()
        runCurrent()
        assertEquals(GeneratePictureDialog.LeavePictures, vm.state.dialog)
        vm.closeDialog()
        make(vm)
        assertNull(vm.state.failure)
    }

    @Test
    fun `each kind of failure shows, and none is tried again by itself`() = runTest(dispatcher) {
        val vm = opened()
        listOf(
            OwnPictureFailure.Refused(null, isMute = true), OwnPictureFailure.Unknown(isLate = true), OwnPictureFailure.Unknown(isLate = false),
            OwnPictureFailure.NotAsked, OwnPictureFailure.NotSetUp, OwnPictureFailure.AlreadyMaking, OwnPictureFailure.NotBegun
        ).forEachIndexed { index, why ->
            make(vm)
            answer(OwnPictureResult.NotMade(why))
            assertEquals(why, vm.state.failure)
            assertTrue(vm.state.canMake)
            assertEquals(index + 1, pictures.asked.size)
        }
    }

    @Test
    fun `Back while a picture is made asks first, and Keep going lets it finish`() = runTest(dispatcher) {
        val vm = opened()
        make(vm)
        vm.back()
        runCurrent()
        assertEquals(GeneratePictureDialog.StopMaking, vm.state.dialog)
        vm.closeDialog()
        runCurrent()
        assertTrue(pictures.stopped.isEmpty())
        vm.back()
        answer(OwnPictureResult.Made(OwnPicture(byteArrayOf(1))))
        assertNull("the question went with what it was about", vm.state.dialog)
        assertEquals(0, vm.state.index)
    }

    @Test
    fun `Stop ends the request at once and ignores a picture that arrives late`() = runTest(dispatcher) {
        val vm = opened()
        make(vm)
        vm.stop()
        vm.stop()
        answer(OwnPictureResult.Made(OwnPicture(byteArrayOf(1))))
        assertNull(vm.state.making)
        assertTrue(vm.state.pictures.isEmpty())
        assertEquals("A baker", vm.state.shows)
        assertEquals(1, pictures.stopped.size)
        assertEquals(listOf<GeneratePictureEvent>(GeneratePictureEvent.Stopped), events)
        pictures.wasAsked = false
        make(vm)
        vm.stop()
        runCurrent()
        assertEquals(1, events.size)
    }

    @Test
    fun `after a minute the page says that it can take longer`() = runTest(dispatcher) {
        val vm = opened()
        make(vm)
        advanceTimeBy(59.seconds)
        assertFalse(vm.state.making!!.isSlow)
        advanceTimeBy(2.seconds)
        assertTrue(vm.state.making!!.isSlow)
    }

    @Test
    fun `the typed fields come back after Android closed the app, with a warning that the picture may have cost something`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = opened(handle)
        vm.setStyle("chalk")
        vm.pickProfile("b")
        make(vm)
        val later = viewModel(handle).state
        assertTrue(later.isOpen)
        assertEquals(listOf("A baker", "chalk", "b"), listOf(later.shows, later.style, later.profile?.id))
        assertNull(later.making)
        assertEquals(OwnPictureFailure.Unknown(isLate = false), later.failure)
        assertEquals(1, pictures.asked.size)
    }

    @Test
    fun `Use this picture hands out the file once, and the page stays open for the crop screen`() = runTest(dispatcher) {
        val vm = opened()
        madeOne(vm)
        vm.use()
        vm.use()
        runCurrent()
        assertEquals(listOf<GeneratePictureEvent>(GeneratePictureEvent.Use("file:///cache/a.jpg")), events)
        assertTrue(vm.state.isOpen)
        pictures.file = null
        vm.use()
        runCurrent()
        assertEquals(GeneratePictureEvent.NotUsed, events.last())
    }

    @Test
    fun `Write it for me fills an empty field, asks before replacing a text, and shows a failure`() = runTest(dispatcher) {
        val vm = opened(shows = "")
        vm.write(CharacterCard(name = "Theo"))
        runCurrent()
        assertTrue("nothing to write from", drafts.answers.isEmpty())
        vm.write(card)
        runCurrent()
        assertTrue(vm.state.isWriting)
        assertFalse(vm.state.canMake)
        drafts.answers.last().complete(DraftResult.Written("Theo leans on a desk.", cutOff = false))
        runCurrent()
        assertEquals("Theo leans on a desk.", vm.state.shows)
        vm.write(card)
        runCurrent()
        assertEquals(GeneratePictureDialog.ReplaceText, vm.state.dialog)
        assertEquals(1, drafts.answers.size)
        vm.replace(card)
        runCurrent()
        assertNull(vm.state.dialog)
        val failure = DraftFailure(DraftFailureCause.Refused)
        drafts.answers.last().complete(DraftResult.Failed(failure))
        runCurrent()
        assertEquals(failure, vm.state.draftFailure)
        assertEquals("Theo leans on a desk.", vm.state.shows)
        assertTrue(pictures.asked.isEmpty())
    }

    @Test
    fun `Back while the description is written stops the writing and keeps the page open`() = runTest(dispatcher) {
        val vm = opened(shows = "")
        vm.write(card)
        runCurrent()
        vm.back()
        drafts.answers.last().complete(DraftResult.Written("Too late.", cutOff = false))
        runCurrent()
        assertTrue(vm.state.isOpen)
        assertFalse(vm.state.isWriting)
        assertEquals("", vm.state.shows)
    }

    @Test
    fun `the state never shows the texts`() = runTest(dispatcher) {
        val vm = opened(shows = "A secret")
        assertFalse(vm.state.toString().contains("secret"))
        assertFalse(OwnPictureWish("A secret", "secret", "a").toString().contains("secret"))
        assertFalse(OwnPictureFailure.Refused("secret", isMute = false).toString().contains("secret"))
    }
}
