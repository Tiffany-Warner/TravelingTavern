package com.tiffles.travelingtavern.ui.gallery

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.FakePictureRepository
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.pictures.GalleryPicture
import com.tiffles.travelingtavern.domain.model.pictures.GalleryResult
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.repository.GalleryRepository
import com.tiffles.travelingtavern.domain.repository.PhonePictureRepository
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureEvent
import com.tiffles.travelingtavern.ui.components.PicturesProblem
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class GalleryViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val characters = FakeCharacterRepository()
    private val settings = FakePictureRepository()
    private val page = FakePageRepository()
    private val events = mutableListOf<LargePictureEvent>()
    private val taken = mutableListOf<String>()
    private var phoneWorks = true
    private var phoneGate: CompletableDeferred<Unit>? = null

    private val all = listOf("a", "b", "c").map { GalleryPicture(it, "/$it", "u$it") }
    private var result: GalleryResult = GalleryResult.Loaded(all)
    private var loads = 0
    private var loadGate: CompletableDeferred<Unit>? = null
    private var deletes = true
    private var deleteGate: CompletableDeferred<Unit>? = null
    private val deleted = mutableListOf<GalleryPicture>()

    private val gallery = object : GalleryRepository {
        override suspend fun load(characterId: String): GalleryResult {
            assertEquals("Ivy.png", characterId)
            loads++
            loadGate?.await()
            return result
        }

        override suspend fun delete(picture: GalleryPicture): Boolean {
            deleted += picture
            deleteGate?.await()
            return deletes
        }
    }
    private val phone = object : PhonePictureRepository {
        override suspend fun savePhoto(path: String): Boolean {
            taken += "save $path"
            phoneGate?.await()
            return phoneWorks
        }

        override suspend fun copy(path: String) = phoneWorks.also { taken += "copy $path" }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        characters.characters.value = listOf(CharacterSummary("Ivy.png", "Ivy", "", "", null))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(fromChat: Boolean = true) = GalleryViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.Gallery.ARG_CHARACTER_ID to "Ivy.png", Routes.FullScreen.Gallery.ARG_FROM_CHAT to fromChat)),
        characters, settings, page, gallery, phone
    ).also { vm ->
        backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        backgroundScope.launch(dispatcher) { vm.events.collect { events += it } }
    }

    private val GalleryViewModel.state get() = uiState.value

    private fun GalleryViewModel.deleteOpen() {
        askToDelete()
        delete()
    }

    @Test
    fun `the first load fills the page, and later ones keep the pictures until they are done`() = runTest(dispatcher) {
        loadGate = CompletableDeferred()
        val vm = viewModel()
        vm.onShown()
        assertNull(vm.state.pictures)
        assertEquals("Ivy", vm.state.name)
        loadGate?.complete(Unit)
        assertEquals(all, vm.state.pictures)
        assertEquals(1, vm.state.reads)

        loadGate = CompletableDeferred()
        result = GalleryResult.Loaded(all.drop(1))
        vm.onShown()
        assertEquals(all, vm.state.pictures)
        loadGate?.complete(Unit)
        assertEquals(all.drop(1), vm.state.pictures)
    }

    @Test
    fun `a failed load keeps the pictures and says why, until a load works`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onShown()
        val ends = mapOf(
            GalleryResult.NoAnswer to PicturesProblem.NotConnected(PageError.Unreachable),
            GalleryResult.LoginRefused to PicturesProblem.NotConnected(PageError.AuthFailed),
            GalleryResult.Failed to PicturesProblem.NotLoaded
        )
        ends.forEach { (end, problem) ->
            result = end
            vm.onShown()
            assertEquals(problem, vm.state.problem)
            assertEquals(all, vm.state.pictures)
        }
        result = GalleryResult.Loaded(all)
        vm.retry()
        assertNull(vm.state.problem)
        assertEquals(0, page.retryCalls)
    }

    @Test
    fun `when the first load fails the gallery doesn't look empty, and Retry shows that it is loading`() = runTest(dispatcher) {
        result = GalleryResult.Failed
        val vm = viewModel()
        vm.onShown()
        assertNull(vm.state.pictures)
        assertEquals(PicturesProblem.NotLoaded, vm.state.problem)
        loadGate = CompletableDeferred()
        vm.retry()
        assertNull(vm.state.problem)
        assertTrue(vm.state.isConnecting)
    }

    @Test
    fun `nothing is read by itself while a picture is deleted`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onShown()
        vm.open(all[0])
        result = GalleryResult.NoAnswer
        vm.onShown()
        deleteGate = CompletableDeferred()
        vm.deleteOpen()
        val before = loads
        advanceTimeBy(60.seconds)
        assertEquals(before, loads)
        result = GalleryResult.Loaded(all.drop(1))
        deleteGate?.complete(Unit)
        assertEquals(before + 1, loads)
        assertNull(vm.state.problem)
    }

    @Test
    fun `a page that is down shows at once, Retry reloads it, and the gallery is read from the new page`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onShown()
        page.pageState.value = PageState.Error(PageError.Unreachable)
        assertEquals(PicturesProblem.NotConnected(PageError.Unreachable), vm.state.problem)
        vm.retry()
        assertEquals(1, page.retryCalls)
        page.pageState.value = PageState.Ready
        val before = loads
        page.pageReady.emit(Unit)
        assertEquals(before + 1, loads)
        assertNull(vm.state.problem)
    }

    @Test
    fun `after a delete the next picture shows, or the one before, and the last one closes the large view`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onShown()
        vm.open(all[1])
        vm.deleteOpen()
        assertEquals(all[2], vm.state.open)
        assertFalse(vm.state.large.asksToDelete)
        vm.deleteOpen()
        assertEquals(all[0], vm.state.open)
        vm.deleteOpen()
        assertNull(vm.state.open)
        assertEquals(emptyList<GalleryPicture>(), vm.state.pictures)
        assertEquals(listOf(all[1], all[2], all[0]), deleted)
        assertEquals(1, loads)
    }

    @Test
    fun `a delete that fails keeps the picture and says so`() = runTest(dispatcher) {
        deletes = false
        val vm = viewModel()
        vm.onShown()
        vm.open(all[1])
        vm.deleteOpen()
        assertEquals(all, vm.state.pictures)
        assertEquals(all[1], vm.state.open)
        assertFalse(vm.state.large.asksToDelete || vm.state.large.isDeleting)
        assertEquals(listOf<LargePictureEvent>(LargePictureEvent.FileNotDeleted), events)
    }

    @Test
    fun `only the dialog deletes, and once`() = runTest(dispatcher) {
        deleteGate = CompletableDeferred()
        val vm = viewModel()
        vm.onShown()
        vm.open(all[0])
        vm.delete()
        vm.askToDelete()
        vm.keep()
        vm.delete()
        assertEquals(emptyList<GalleryPicture>(), deleted)
        vm.deleteOpen()
        vm.delete()
        vm.keep()
        vm.close()
        assertEquals(listOf(all[0]), deleted)
        assertEquals(all[0], vm.state.open)
        assertTrue(vm.state.large.asksToDelete && vm.state.large.isDeleting)
    }

    @Test
    fun `a list asked for before a delete is asked for again after it`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onShown()
        vm.open(all[0])
        loadGate = CompletableDeferred()
        vm.onShown()
        deleteGate = CompletableDeferred()
        vm.deleteOpen()
        loadGate?.complete(Unit)
        assertEquals(2, loads)
        assertEquals(all[0], vm.state.open)
        result = GalleryResult.Loaded(all.drop(1))
        deleteGate?.complete(Unit)
        assertEquals(3, loads)
        assertEquals(all.drop(1), vm.state.pictures)
    }

    @Test
    fun `a reload asked for during a delete waits, and the next delete takes the picture on screen`() = runTest(dispatcher) {
        listOf(true, false).forEach { answered ->
            deletes = answered
            result = GalleryResult.Loaded(all)
            deleteGate = null
            val vm = viewModel()
            vm.onShown()
            vm.open(all[0])
            deleteGate = CompletableDeferred()
            vm.deleteOpen()
            result = GalleryResult.Loaded(listOf(GalleryPicture("new", "/new", "unew")) + all.drop(1))
            vm.onShown()
            assertEquals(all, vm.state.pictures)
            vm.open(all[2])
            deleteGate?.complete(Unit)
            assertEquals(all[2], vm.state.open)
            assertEquals("new", vm.state.pictures?.first()?.file)
            deleted.clear()
            vm.deleteOpen()
            assertEquals(listOf(all[2]), deleted)
        }
    }

    @Test
    fun `an open picture that is gone after a reload makes way for the next one, and its dialog closes`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onShown()
        vm.open(all[1])
        vm.askToDelete()
        result = GalleryResult.Loaded(listOf(all[0], all[2]))
        vm.onShown()
        assertEquals(all[2], vm.state.open)
        assertFalse(vm.state.large.asksToDelete)
    }

    @Test
    fun `Save and Copy use the open picture's address, one at a time, and say whether it worked`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onShown()
        vm.save()
        vm.open(all[1])
        phoneGate = CompletableDeferred()
        vm.save()
        assertTrue(vm.state.large.isTaking)
        vm.save()
        vm.copy()
        phoneGate?.complete(Unit)
        assertFalse(vm.state.large.isTaking)
        phoneWorks = false
        vm.copy()
        assertEquals(listOf("save /b", "copy /b"), taken)
        assertEquals(listOf(LargePictureEvent.Saved, LargePictureEvent.NotCopied), events)
    }

    @Test
    fun `Make a picture is offered only when opened from a chat and when SillyTavern supports pictures`() = runTest(dispatcher) {
        assertTrue(viewModel(fromChat = true).state.canMakePicture)
        assertFalse(viewModel(fromChat = false).state.canMakePicture)
        settings.settings.value = PictureSettings(isSupported = false)
        assertFalse(viewModel(fromChat = true).state.canMakePicture)
    }

    @Test
    fun `picture settings are offered once pictures are set up`() = runTest(dispatcher) {
        val vm = viewModel()
        assertFalse(vm.state.hasPictureSettings)
        val profile = PictureProfile("a", "Main", PictureService.Google, PictureModel("a", "A", takesPortrait = true))
        settings.settings.value = PictureSettings(profiles = listOf(profile), defaultId = "a")
        assertTrue(vm.state.hasPictureSettings)
    }
}
