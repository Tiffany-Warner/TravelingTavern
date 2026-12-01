package com.tiffles.travelingtavern.ui.lorebooks

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.entry
import com.tiffles.travelingtavern.domain.lorebook
import com.tiffles.travelingtavern.domain.model.LorebookPicture
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.usecase.DeleteLorebookUseCase
import com.tiffles.travelingtavern.domain.usecase.GetCharacterLibraryUseCase
import com.tiffles.travelingtavern.domain.usecase.GetLorebookEntriesUseCase
import com.tiffles.travelingtavern.domain.usecase.GetLorebooksUseCase
import com.tiffles.travelingtavern.domain.usecase.SetLorebookActiveUseCase
import com.tiffles.travelingtavern.domain.usecase.SetLorebookPhotoUseCase
import com.tiffles.travelingtavern.domain.usecase.SetLorebookPictureUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LorebookDetailViewModelTest {

    private val lorebooks = FakeLorebookRepository()
    private val characters = FakeCharacterRepository()
    private val seraphina = character("Seraphina")

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        characters.characters.value = listOf(seraphina)
        lorebooks.lorebooks.value = listOf(lorebook("Eldoria", characterIds = listOf(seraphina.id)))
        lorebooks.entriesByName["Eldoria"] = listOf(entry(0), entry(1))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = LorebookDetailViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.LorebookDetail.ARG_NAME to "Eldoria")),
        GetLorebooksUseCase(lorebooks, characters),
        GetLorebookEntriesUseCase(lorebooks),
        SetLorebookActiveUseCase(lorebooks),
        DeleteLorebookUseCase(lorebooks),
        SetLorebookPictureUseCase(lorebooks),
        SetLorebookPhotoUseCase(lorebooks),
        GetCharacterLibraryUseCase(characters),
        lorebooks
    )

    private fun TestScope.collected(vm: LorebookDetailViewModel) = vm.also {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
    }

    private val LorebookDetailViewModel.success get() = uiState.value as LorebookDetailUiState.Success

    @Test
    fun `shows entries and where it's attached`() = runTest {
        val vm = collected(viewModel())

        assertEquals(listOf(0, 1), vm.success.entries.map { it.uid })
        assertEquals(listOf(seraphina), vm.success.characters)
        assertFalse(vm.success.isGlobal)
    }

    @Test
    fun `a lorebook that no longer exists is NotFound, other failures LoadFailed`() = runTest {
        lorebooks.entriesByName.clear()
        assertEquals(LorebookDetailUiState.NotFound, collected(viewModel()).uiState.value)

        lorebooks.failure = LorebookFailure.Failed
        assertEquals(LorebookDetailUiState.LoadFailed, collected(viewModel()).uiState.value)
    }

    @Test
    fun `the switch shows the new value at once and keeps it until SillyTavern confirms`() = runTest {
        val vm = collected(viewModel())
        lorebooks.actionGate = CompletableDeferred()

        vm.setGlobal(true)
        assertTrue(vm.success.isGlobal)
        assertTrue(vm.success.isWorking)

        lorebooks.actionGate!!.complete(Unit)
        assertEquals(listOf("Eldoria" to true), lorebooks.globalChanges)
        assertTrue(vm.success.isGlobal)

        lorebooks.lorebooks.value = listOf(lorebook("Eldoria", global = true, characterIds = listOf(seraphina.id)))
        assertTrue(vm.success.isGlobal)
        assertFalse(vm.success.isWorking)
    }

    @Test
    fun `a failed toggle goes back and reports it`() = runTest {
        val vm = collected(viewModel())
        val failures = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.actionFailed.collect { failures += it } }
        lorebooks.failure = LorebookFailure.Failed

        vm.setGlobal(true)

        assertFalse(vm.success.isGlobal)
        assertEquals(1, failures.size)
    }

    @Test
    fun `deleting closes the screen`() = runTest {
        val vm = collected(viewModel())
        val closed = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.closed.collect { closed += it } }

        vm.delete()

        assertEquals(listOf("Eldoria"), lorebooks.deleted)
        assertEquals(1, closed.size)
    }

    @Test
    fun `entries reload after one of them changed`() = runTest {
        val vm = collected(viewModel())
        lorebooks.entriesByName["Eldoria"] = listOf(entry(0))

        lorebooks.entriesChanged.emit("Other")
        assertEquals(2, vm.success.entries.size)

        lorebooks.entriesChanged.emit("Eldoria")
        assertEquals(1, vm.success.entries.size)
    }

    @Test
    fun `picture characters list the attached ones first, then the rest by name`() = runTest {
        val bob = character("Bob")
        val zed = character("Zed")
        characters.characters.value = listOf(zed, seraphina, bob)

        val vm = collected(viewModel())

        assertEquals(listOf(seraphina, bob, zed), vm.success.pictureCharacters)
    }

    @Test
    fun `the stored picture reaches the screen`() = runTest {
        val picture = LorebookPicture.Character(seraphina.id)
        lorebooks.lorebooks.value = listOf(lorebook("Eldoria", picture = picture))

        assertEquals(picture, collected(viewModel()).success.picture)
    }

    @Test
    fun `using a character's picture saves it and reports it once done`() = runTest {
        val vm = collected(viewModel())
        val saved = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.pictureSaved.collect { saved += it } }
        lorebooks.actionGate = CompletableDeferred()

        vm.useCharacterPicture(seraphina)
        assertTrue(vm.success.isWorking)
        assertTrue(saved.isEmpty())

        lorebooks.actionGate!!.complete(Unit)
        assertEquals(listOf("Eldoria" to LorebookPicture.Character(seraphina.id)), lorebooks.pictureChanges)
        assertEquals(1, saved.size)
        assertFalse(vm.success.isWorking)
    }

    @Test
    fun `choosing a photo saves it and reports it once done`() = runTest {
        val vm = collected(viewModel())
        val saved = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.pictureSaved.collect { saved += it } }
        lorebooks.actionGate = CompletableDeferred()

        vm.usePhoto("content://picked/1")
        assertTrue(vm.success.isWorking)
        assertTrue(saved.isEmpty())

        lorebooks.actionGate!!.complete(Unit)
        assertEquals(listOf("Eldoria" to "content://picked/1"), lorebooks.photoChanges)
        assertEquals(1, saved.size)
        assertFalse(vm.success.isWorking)
    }

    @Test
    fun `replacing a photo with another sends only the new one (the bridge deletes the old file)`() = runTest {
        lorebooks.lorebooks.value = listOf(lorebook("Eldoria", picture = LorebookPicture.Photo("user/images/tt-lorebooks/a.jpg", "http://192.0.2.1:8000/a")))
        val vm = collected(viewModel())

        vm.usePhoto("content://picked/2")

        assertEquals(listOf("Eldoria" to "content://picked/2"), lorebooks.photoChanges)
        assertTrue(lorebooks.pictureChanges.isEmpty())
    }

    @Test
    fun `a failed photo reports it and keeps the old picture`() = runTest {
        val old = LorebookPicture.Character(seraphina.id)
        lorebooks.lorebooks.value = listOf(lorebook("Eldoria", picture = old))
        val vm = collected(viewModel())
        val failed = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.pictureFailed.collect { failed += it } }
        lorebooks.failure = LorebookFailure.Failed

        vm.usePhoto("content://picked/1")

        assertEquals(1, failed.size)
        assertEquals(old, vm.success.picture)
        assertFalse(vm.success.isWorking)
    }

    @Test
    fun `a photo while another change runs is ignored`() = runTest {
        val vm = collected(viewModel())
        lorebooks.actionGate = CompletableDeferred()

        vm.useCharacterPicture(seraphina)
        vm.usePhoto("content://picked/1")
        lorebooks.actionGate!!.complete(Unit)

        assertTrue(lorebooks.photoChanges.isEmpty())
    }

    @Test
    fun `removing saves no picture`() = runTest {
        val vm = collected(viewModel())

        vm.removePicture()

        assertEquals(listOf("Eldoria" to null), lorebooks.pictureChanges)
    }

    @Test
    fun `a failed picture change reports it and doesn't report a save`() = runTest {
        val vm = collected(viewModel())
        val saved = mutableListOf<Unit>()
        val failed = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.pictureSaved.collect { saved += it } }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.pictureFailed.collect { failed += it } }
        lorebooks.failure = LorebookFailure.Failed

        vm.useCharacterPicture(seraphina)

        assertTrue(saved.isEmpty())
        assertEquals(1, failed.size)
        assertFalse(vm.success.isWorking)
    }

    @Test
    fun `a second picture change while one runs is ignored`() = runTest {
        val vm = collected(viewModel())
        lorebooks.actionGate = CompletableDeferred()

        vm.useCharacterPicture(seraphina)
        vm.removePicture()
        lorebooks.actionGate!!.complete(Unit)

        assertEquals(listOf("Eldoria" to LorebookPicture.Character(seraphina.id)), lorebooks.pictureChanges)
    }
}
