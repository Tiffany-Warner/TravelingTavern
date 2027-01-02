package com.tiffles.travelingtavern.ui.lorebooks

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.entry
import com.tiffles.travelingtavern.domain.lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookTie
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.usecase.lorebooks.DeleteLorebookUseCase
import com.tiffles.travelingtavern.domain.usecase.characters.GetCharacterLibraryUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebookEntriesUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SetLorebookActiveUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SetLorebookPhotoUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SetLorebookPictureUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.advanceTimeBy
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.PageError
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LorebookDetailViewModelTest {

    private val lorebooks = FakeLorebookRepository()
    private val page = FakePageRepository()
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
        lorebooks,
        page
    )

    private fun TestScope.collected(vm: LorebookDetailViewModel) = vm.also {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
    }

    private val LorebookDetailViewModel.success get() = uiState.value as LorebookDetailUiState.Success

    @Test
    fun `shows entries and where it's attached`() = runTest {
        val vm = collected(viewModel())

        assertEquals(listOf(0, 1), vm.success.entries.map { it.uid })
        assertTrue(vm.success.primaryCharacters.isEmpty())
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
    fun `Retry reads only once the reloaded page is ready, showing Loading meanwhile`() = runTest {
        lorebooks.failure = LorebookFailure.Failed
        val vm = collected(viewModel())
        assertEquals(LorebookDetailUiState.LoadFailed, vm.uiState.value)
        lorebooks.failure = null
        val readsBefore = lorebooks.entriesCalls
        page.reloadGate = CompletableDeferred()

        vm.retry()
        assertEquals(1, page.reloadPageCalls)
        assertEquals(LorebookDetailUiState.Loading, vm.uiState.value)
        assertEquals("nothing sent to the page being replaced", readsBefore, lorebooks.entriesCalls)

        page.reloadGate!!.complete(true)
        assertEquals(readsBefore + 1, lorebooks.entriesCalls)
        assertEquals(2, vm.success.entries.size)
    }

    @Test
    fun `Retry with no ready page within the bound fails again, and can be tapped again`() = runTest {
        lorebooks.failure = LorebookFailure.Failed
        val vm = collected(viewModel())
        lorebooks.failure = null
        val readsBefore = lorebooks.entriesCalls
        page.reloadGate = CompletableDeferred(false)

        vm.retry()

        assertEquals(LorebookDetailUiState.LoadFailed, vm.uiState.value)
        assertEquals(readsBefore, lorebooks.entriesCalls)

        page.reloadGate = null
        vm.retry()
        assertEquals(2, page.reloadPageCalls)
        assertEquals(2, vm.success.entries.size)
    }

    @Test
    fun `a second Retry while one waits is ignored`() = runTest {
        lorebooks.failure = LorebookFailure.Failed
        val vm = collected(viewModel())
        page.reloadGate = CompletableDeferred()

        vm.retry()
        vm.retry()

        assertEquals(1, page.reloadPageCalls)
    }

    @Test
    fun `a fresh page re-reads, keeping the loaded entries until the answer`() = runTest {
        val vm = collected(viewModel())
        assertEquals(2, vm.success.entries.size)
        lorebooks.entriesByName["Eldoria"] = listOf(entry(0), entry(1), entry(2))
        lorebooks.entriesGate = CompletableDeferred()

        page.pageReady.emit(Unit)
        assertEquals("old entries stay on screen", 2, vm.success.entries.size)

        lorebooks.entriesGate!!.complete(Unit)
        assertEquals(3, vm.success.entries.size)
    }

    @Test
    fun `a fresh page after a failure recovers by itself`() = runTest {
        lorebooks.failure = LorebookFailure.Failed
        val vm = collected(viewModel())
        assertEquals(LorebookDetailUiState.LoadFailed, vm.uiState.value)
        lorebooks.failure = null

        page.pageReady.emit(Unit)

        assertEquals(2, vm.success.entries.size)
        assertEquals(0, page.reloadPageCalls)
    }

    @Test
    fun `a fresh page whose re-read fails keeps the loaded entries`() = runTest {
        val vm = collected(viewModel())
        lorebooks.failure = LorebookFailure.Failed

        page.pageReady.emit(Unit)

        assertEquals(2, vm.success.entries.size)
    }

    @Test
    fun `a fresh page that no longer has the lorebook shows NotFound`() = runTest {
        val vm = collected(viewModel())
        lorebooks.entriesByName.clear()

        page.pageReady.emit(Unit)

        assertEquals(LorebookDetailUiState.NotFound, vm.uiState.value)
    }

    @Test
    fun `a newer read replaces one still running`() = runTest {
        val vm = collected(viewModel())
        val first = CompletableDeferred<Unit>()
        lorebooks.entriesGate = first
        page.pageReady.emit(Unit)
        val second = CompletableDeferred<Unit>()
        lorebooks.entriesGate = second
        page.pageReady.emit(Unit)
        lorebooks.entriesByName["Eldoria"] = listOf(entry(0), entry(1), entry(2))

        first.complete(Unit)
        assertEquals("the replaced read shows nothing", 2, vm.success.entries.size)

        second.complete(Unit)
        assertEquals(3, vm.success.entries.size)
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
    fun `a delete that ends while the screen isn't collecting (a rotation) still closes it`() = runTest {
        val vm = collected(viewModel())

        vm.delete()
        val closed = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.closed.collect { closed += it } }

        assertEquals(1, closed.size)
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
    fun `a failed delete says so, keeps the lorebook open and can be tried again`() = runTest {
        val vm = collected(viewModel())
        val closed = mutableListOf<Unit>()
        val failures = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.closed.collect { closed += it } }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.actionFailed.collect { failures += it } }
        lorebooks.failure = LorebookFailure.Failed

        vm.delete()

        assertEquals(1, failures.size)
        assertTrue(closed.isEmpty())

        lorebooks.failure = null
        vm.delete()

        assertEquals(1, closed.size)
    }

    @Test
    fun `clearing deletes the entries shown, in one go, and leaves the lorebook open`() = runTest {
        val vm = collected(viewModel())
        val cleared = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.entriesCleared.collect { cleared += it } }

        vm.clearEntries()

        assertEquals(listOf("Eldoria" to listOf(0, 1)), lorebooks.clearedEntries)
        assertEquals(1, cleared.size)
        assertTrue(lorebooks.deleted.isEmpty())
        assertFalse(vm.success.isWorking)
    }

    @Test
    fun `clearing runs once at a time, and not at all without entries`() = runTest {
        val vm = collected(viewModel())
        lorebooks.actionGate = CompletableDeferred()

        vm.clearEntries()
        assertTrue(vm.success.isWorking)
        vm.clearEntries()
        lorebooks.actionGate!!.complete(Unit)
        lorebooks.entriesChanged.emit("Eldoria")
        vm.clearEntries()

        assertEquals(1, lorebooks.clearedEntries.size)
        assertTrue(vm.success.entries.isEmpty())
    }

    @Test
    fun `a failed clear reports it and reads the entries again, keeping them when that fails too`() = runTest {
        val vm = collected(viewModel())
        val failed = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.actionFailed.collect { failed += it } }
        lorebooks.failure = LorebookFailure.Failed
        val readsBefore = lorebooks.entriesCalls

        vm.clearEntries()

        assertEquals(1, failed.size)
        assertEquals(readsBefore + 1, lorebooks.entriesCalls)
        assertEquals(2, vm.success.entries.size)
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
    fun `the cover shown at the top matches the grid's`() = runTest {
        val crop = PhotoCrop(0f, 0f, 1f, 0.5f)
        lorebooks.lorebooks.value = listOf(lorebook("Eldoria", picture = LorebookPicture.Character(seraphina.id, crop)))

        val state = collected(viewModel()).success

        assertEquals(seraphina.portraitUrl, state.coverUrl)
        assertEquals(crop, state.coverCrop)
        assertTrue(state.coverIsPortrait)
    }

    @Test
    fun `a lorebook without a picture shows no cover`() = runTest {
        val state = collected(viewModel()).success

        assertEquals(null, state.coverUrl)
        assertEquals(null, state.coverCrop)
    }

    @Test
    fun `using a character's picture saves it with its framing and reports it once done`() = runTest {
        val vm = collected(viewModel())
        val saved = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.pictureSaved.collect { saved += it } }
        lorebooks.actionGate = CompletableDeferred()
        val crop = PhotoCrop(left = 0f, top = 0f, right = 1f, bottom = 0.5f)

        vm.useCharacterPicture(seraphina, crop)
        assertTrue(vm.success.isWorking)
        assertTrue(saved.isEmpty())

        lorebooks.actionGate!!.complete(Unit)
        assertEquals(listOf("Eldoria" to LorebookPicture.Character(seraphina.id, crop)), lorebooks.pictureChanges)
        assertEquals(1, saved.size)
        assertFalse(vm.success.isWorking)
    }

    @Test
    fun `choosing a photo saves it and reports it once done`() = runTest {
        val vm = collected(viewModel())
        val saved = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.pictureSaved.collect { saved += it } }
        lorebooks.actionGate = CompletableDeferred()

        vm.usePhoto("content://picked/1", PhotoCrop.Full)
        assertTrue(vm.success.isWorking)
        assertTrue(saved.isEmpty())

        lorebooks.actionGate!!.complete(Unit)
        assertEquals(listOf("Eldoria" to "content://picked/1"), lorebooks.photoChanges)
        assertEquals(1, saved.size)
        assertFalse(vm.success.isWorking)
    }

    @Test
    fun `replacing a photo with another sends only the new one and its crop (the bridge deletes the old file)`() = runTest {
        val crop = PhotoCrop(left = 0f, top = 0.25f, right = 1f, bottom = 1f)
        lorebooks.lorebooks.value = listOf(lorebook("Eldoria", picture = LorebookPicture.Photo("user/images/tt-lorebooks/a.jpg", "http://192.0.2.1:8000/a")))
        val vm = collected(viewModel())

        vm.usePhoto("content://picked/2", crop)

        assertEquals(listOf("Eldoria" to "content://picked/2"), lorebooks.photoChanges)
        assertEquals(listOf(crop), lorebooks.photoCrops)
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

        vm.usePhoto("content://picked/1", PhotoCrop.Full)

        assertEquals(1, failed.size)
        assertEquals(old, vm.success.picture)
        assertFalse(vm.success.isWorking)
    }

    @Test
    fun `a photo while another change runs is ignored`() = runTest {
        val vm = collected(viewModel())
        lorebooks.actionGate = CompletableDeferred()

        vm.useCharacterPicture(seraphina, crop = null)
        vm.usePhoto("content://picked/1", PhotoCrop.Full)
        lorebooks.actionGate!!.complete(Unit)

        assertTrue(lorebooks.photoChanges.isEmpty())
    }

    @Test
    fun `removing the picture saves that the lorebook has none`() = runTest {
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

        vm.useCharacterPicture(seraphina, crop = null)

        assertTrue(saved.isEmpty())
        assertEquals(1, failed.size)
        assertFalse(vm.success.isWorking)
    }

    @Test
    fun `a second picture change while one runs is ignored`() = runTest {
        val vm = collected(viewModel())
        lorebooks.actionGate = CompletableDeferred()

        vm.useCharacterPicture(seraphina, crop = null)
        vm.removePicture()
        lorebooks.actionGate!!.complete(Unit)

        assertEquals(listOf("Eldoria" to LorebookPicture.Character(seraphina.id)), lorebooks.pictureChanges)
    }

    // ---- Ties ----------------------------------------------------------------------------

    private val mara = character("Mara")
    private val elias = character("Elias")

    /** Seraphina ties Eldoria as an Additional Lorebook, Mara as her Primary; Elias doesn't. */
    private fun withTies() {
        characters.characters.value = listOf(seraphina, mara, elias)
        lorebooks.lorebooks.value = listOf(
            lorebook("Eldoria", characterIds = listOf(seraphina.id, mara.id), primaryCharacterIds = listOf(mara.id))
        )
    }

    /** What SillyTavern reports after a change: [ids] tied, Mara still Primary. */
    private fun reportTied(vararg ids: String) {
        lorebooks.lorebooks.value = listOf(lorebook("Eldoria", characterIds = ids.toList(), primaryCharacterIds = listOf(mara.id)))
    }

    private fun LorebookDetailViewModel.option(id: String) = success.tieOptions.single { it.character.id == id }

    @Test
    fun `only the characters whose Primary Lorebook it is are named for the delete`() = runTest {
        withTies()
        val vm = collected(viewModel())

        assertEquals(listOf(mara), vm.success.primaryCharacters)
    }

    @Test
    fun `the Tied to row marks the Primary, and the sheet lists tied characters first with the Primary locked`() = runTest {
        withTies()
        val vm = collected(viewModel())

        assertEquals(
            listOf(LorebookTie(mara, isPrimary = true), LorebookTie(seraphina, isPrimary = false)),
            vm.success.ties
        )
        assertEquals(listOf(mara.id, seraphina.id, elias.id), vm.success.tieOptions.map { it.character.id })
        assertEquals(TieOption(mara, isTied = true, isPrimary = true), vm.option(mara.id))
        assertEquals(TieOption(elias, isTied = false, isPrimary = false), vm.option(elias.id))
    }

    @Test
    fun `checking a character ties it at once and shows it until SillyTavern reports it`() = runTest {
        withTies()
        val vm = collected(viewModel())

        vm.setTie(elias.id, tied = true)

        assertEquals(listOf(Triple("Eldoria", elias.id, true)), lorebooks.tieChanges)
        assertTrue(vm.option(elias.id).isTied)
        assertTrue("still saving until the list says so", vm.option(elias.id).isSaving)
        assertTrue(vm.success.ties.any { it.character == elias && !it.isPrimary })

        reportTied(seraphina.id, mara.id, elias.id)

        assertEquals(TieOption(elias, isTied = true, isPrimary = false), vm.option(elias.id))
    }

    @Test
    fun `unchecking asks first and sends nothing until Untie`() = runTest {
        withTies()
        val vm = collected(viewModel())

        vm.setTie(seraphina.id, tied = false)

        assertEquals(seraphina, vm.success.untieCharacter)
        assertFalse("an Additional one", vm.success.untieIsPrimary)
        assertTrue(lorebooks.tieChanges.isEmpty())
        assertTrue(vm.option(seraphina.id).isTied)

        vm.confirmUntie()

        assertNull(vm.success.untieCharacter)
        assertEquals(listOf(Triple("Eldoria", seraphina.id, false)), lorebooks.tieChanges)
        assertFalse(vm.option(seraphina.id).isTied)
        assertTrue(vm.success.ties.none { it.character == seraphina })
    }

    @Test
    fun `Cancel on the untie confirmation sends nothing and keeps the tie`() = runTest {
        withTies()
        val vm = collected(viewModel())

        vm.setTie(seraphina.id, tied = false)
        vm.cancelUntie()

        assertNull(vm.success.untieCharacter)
        assertTrue(lorebooks.tieChanges.isEmpty())
        assertTrue(vm.option(seraphina.id).isTied)
    }

    @Test
    fun `a failed tie puts the old state back and says so`() = runTest {
        withTies()
        val vm = collected(viewModel())
        var failures = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.tieFailed.collect { failures++ } }
        lorebooks.failure = LorebookFailure.Failed

        vm.setTie(elias.id, tied = true)

        assertEquals(1, failures)
        assertEquals(TieOption(elias, isTied = false, isPrimary = false), vm.option(elias.id))
        assertTrue(vm.success.ties.none { it.character == elias })
    }

    @Test
    fun `a change still saving can't be changed again`() = runTest {
        withTies()
        val vm = collected(viewModel())
        lorebooks.actionGate = CompletableDeferred()

        vm.setTie(elias.id, tied = true)
        vm.setTie(elias.id, tied = false)

        assertNull("no confirmation while it saves", vm.success.untieCharacter)
        assertTrue(vm.option(elias.id).isSaving)

        lorebooks.actionGate!!.complete(Unit)

        assertEquals("one write: the tie, not the untie tapped while it saved", listOf(Triple("Eldoria", elias.id, true)), lorebooks.tieChanges)
    }

    @Test
    fun `unchecking the Primary asks first, marked as the Primary, then unties it from the card`() = runTest {
        withTies()
        val vm = collected(viewModel())

        vm.setTie(mara.id, tied = false)

        assertEquals(mara, vm.success.untieCharacter)
        assertTrue(vm.success.untieIsPrimary)
        assertTrue(lorebooks.primaryUnties.isEmpty())

        vm.confirmUntie()

        assertEquals(listOf("Eldoria" to mara.id), lorebooks.primaryUnties)
        assertTrue("no Additional write for a Primary", lorebooks.tieChanges.isEmpty())
        assertFalse(vm.option(mara.id).isTied)
    }

    @Test
    fun `a Primary untie is confirmed by the Primary list, and a book that stays Additional shows tied`() = runTest {
        withTies()
        val vm = collected(viewModel())

        vm.setTie(mara.id, tied = false)
        vm.confirmUntie()
        assertTrue("waits for the list", vm.option(mara.id).isSaving)
        lorebooks.lorebooks.value = listOf(lorebook("Eldoria", characterIds = listOf(seraphina.id, mara.id), primaryCharacterIds = emptyList()))

        assertEquals(TieOption(mara, isTied = true, isPrimary = false), vm.option(mara.id))
    }

    @Test
    fun `a failed Primary untie keeps the Primary and says so`() = runTest {
        withTies()
        val vm = collected(viewModel())
        var failures = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.tieFailed.collect { failures++ } }
        lorebooks.failure = LorebookFailure.Failed

        vm.setTie(mara.id, tied = false)
        vm.confirmUntie()

        assertEquals(1, failures)
        assertEquals(TieOption(mara, isTied = true, isPrimary = true), vm.option(mara.id))
    }

    @Test
    fun `a tie SillyTavern saved but the list never shows goes back to the list after the wait, with no failure`() = runTest {
        withTies()
        val vm = collected(viewModel())
        var failures = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.tieFailed.collect { failures++ } }

        vm.setTie(elias.id, tied = true)
        assertTrue(vm.option(elias.id).isSaving)

        advanceTimeBy(5.seconds)
        runCurrent()

        assertEquals(TieOption(elias, isTied = false, isPrimary = false), vm.option(elias.id))
        assertEquals(0, failures)
    }

    @Test
    fun `a failed untie puts the tie back and says so`() = runTest {
        withTies()
        val vm = collected(viewModel())
        var failures = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.tieFailed.collect { failures++ } }
        lorebooks.failure = LorebookFailure.Failed

        vm.setTie(seraphina.id, tied = false)
        vm.confirmUntie()

        assertEquals(1, failures)
        assertEquals(TieOption(seraphina, isTied = true, isPrimary = false), vm.option(seraphina.id))
        assertTrue(vm.success.ties.any { it.character == seraphina })
    }

    @Test
    fun `a pending untie is dropped when the page fails, so its dialog doesn't come back`() = runTest {
        withTies()
        val vm = collected(viewModel())
        vm.setTie(seraphina.id, tied = false)

        lorebooks.pageState.value = PageState.Error(PageError.Unreachable)
        lorebooks.pageState.value = PageState.Ready

        assertNull(vm.success.untieCharacter)
        vm.confirmUntie()
        assertTrue(lorebooks.tieChanges.isEmpty())
    }

    @Test
    fun `while one change is being saved, another tap does nothing`() = runTest {
        val vm = collected(viewModel())
        lorebooks.actionGate = CompletableDeferred()

        vm.delete()
        vm.delete()
        vm.setGlobal(true)
        vm.removePicture()
        lorebooks.actionGate!!.complete(Unit)

        assertEquals(listOf("Eldoria"), lorebooks.deleted)
        assertEquals(0, lorebooks.globalChanges.size)
        assertEquals(0, lorebooks.pictureChanges.size)
    }
}
