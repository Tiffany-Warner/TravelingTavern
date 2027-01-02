package com.tiffles.travelingtavern.ui.settings.presets

import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakePresetImportRepository
import com.tiffles.travelingtavern.domain.FakePresetRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.presets.PresetNameError
import com.tiffles.travelingtavern.domain.model.presets.PresetRename
import com.tiffles.travelingtavern.domain.model.presets.PresetSwitch
import com.tiffles.travelingtavern.domain.model.presets.Presets
import com.tiffles.travelingtavern.domain.model.presets.UnsavedChanges
import com.tiffles.travelingtavern.domain.usecase.presets.IsGeneratingUseCase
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
class PresetsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakePresetRepository()
    private val connections = FakeApiConnectionRepository()
    private val notices = mutableListOf<PresetsNotice>()
    private lateinit var vm: PresetsViewModel

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun test(presets: Presets? = Presets(listOf("A", "B", "C"), "A"), body: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        repository.presets.value = presets
        vm = PresetsViewModel(repository, FakePresetImportRepository(), IsGeneratingUseCase(connections, FakeMemoryBooksRepository(), FakeSummariesRepository()))
        backgroundScope.launch { vm.uiState.collect {} }
        backgroundScope.launch { vm.notices.collect { notices += it } }
        body()
    }

    private val content get() = vm.uiState.value as PresetsUiState.Content

    /** The next switch or rename waits until the returned answer is completed. */
    private fun holdSwitch() = CompletableDeferred<PresetSwitch>().also { repository.switchAnswer = it }
    private fun holdRename() = CompletableDeferred<PresetRename>().also { repository.renameAnswer = it }

    private fun openSheet() {
        repository.switchAnswer = CompletableDeferred(PresetSwitch.HasUnsavedChanges)
        vm.use("B")
        assertEquals(UnsavedSheet("B"), content.unsaved)
    }

    @Test
    fun `the page shows loading, then an error when no list came, and Retry asks again without reloading the page`() = test(presets = null) {
        repository.refreshAnswer = CompletableDeferred()
        vm = PresetsViewModel(repository, FakePresetImportRepository(), IsGeneratingUseCase(connections, FakeMemoryBooksRepository(), FakeSummariesRepository()))
        backgroundScope.launch { vm.uiState.collect {} }
        assertEquals(PresetsUiState.Loading, vm.uiState.value)
        repository.refreshAnswer.complete(false)
        assertEquals(PresetsUiState.Error(PageError.Unreachable), vm.uiState.value)
        val before = repository.refreshCount
        repository.refreshAnswer = CompletableDeferred()
        vm.retry()
        assertEquals(PresetsUiState.Loading, vm.uiState.value)
        assertEquals(before + 1 to 0, repository.refreshCount to repository.retryCount)
        repository.presets.value = Presets(listOf("A"), "A")
        assertEquals(listOf("A"), content.names)
    }

    @Test
    fun `Retry reloads a page that failed`() = test(presets = null) {
        repository.refreshAnswer = CompletableDeferred(false)
        vm = PresetsViewModel(repository, FakePresetImportRepository(), IsGeneratingUseCase(connections, FakeMemoryBooksRepository(), FakeSummariesRepository()))
        backgroundScope.launch { vm.uiState.collect {} }
        assertEquals(PresetsUiState.Error(PageError.Unreachable), vm.uiState.value)
        repository.pageState.value = PageState.Error(PageError.Unreachable)
        vm.retry()
        assertEquals(1, repository.retryCount)
        repository.pageState.value = PageState.Loading
        assertEquals(PresetsUiState.Loading, vm.uiState.value)
    }

    @Test
    fun `a page error shows with Retry, and another API shows that presets aren't available`() = test {
        repository.pageState.value = PageState.Error(PageError.AuthFailed)
        assertEquals(PresetsUiState.Error(PageError.AuthFailed), vm.uiState.value)
        vm.retry()
        assertEquals(1, repository.retryCount)
        repository.pageState.value = PageState.Ready
        repository.presets.value = Presets(emptyList(), null, isChatCompletion = false, apiName = "Text Completion")
        assertEquals(PresetsUiState.OtherApi("Text Completion"), vm.uiState.value)
    }

    @Test
    fun `a tap switches, and only SillyTavern moves the mark`() = test {
        val answer = holdSwitch()
        vm.use("B")
        assertEquals(listOf<Pair<String, UnsavedChanges?>>("B" to null), repository.switches)
        assertEquals("A" to "B", content.selected to content.switchingTo)
        assertFalse(content.canChange)
        vm.use("C")
        vm.startRename("C")
        assertEquals(1, repository.switches.size)
        assertNull(content.renaming)

        answer.complete(PresetSwitch.Done)
        assertEquals("A" to null, content.selected to content.switchingTo)
        repository.presets.value = Presets(listOf("A", "B", "C"), "B")
        assertEquals("B", content.selected)
        assertTrue(notices.isEmpty())
    }

    @Test
    fun `nothing happens when tapping the preset in use, a missing one, or any while a reply is written`() = test {
        vm.use("A")
        vm.use("Z")
        connections.generating.value = true
        assertTrue(content.generating)
        vm.use("B")
        vm.startRename("B")
        assertTrue(repository.switches.isEmpty())
        assertNull(content.renaming)
    }

    @Test
    fun `a failed switch shows a message, one refused by the lease doesn't`() = test {
        repository.switchAnswer = CompletableDeferred(PresetSwitch.Failed)
        vm.use("B")
        assertEquals(listOf(PresetsNotice.SwitchFailed), notices)
        repository.switchAnswer = CompletableDeferred(PresetSwitch.Refused)
        vm.use("B")
        assertEquals(1, notices.size)
        assertNull(content.switchingTo)
    }

    @Test
    fun `the unsaved changes sheet can be closed, or the switch made without saving them`() = test {
        openSheet()
        vm.dismissUnsaved()
        assertNull(content.unsaved)
        assertEquals(1, repository.switches.size)

        openSheet()
        val answer = holdSwitch()
        vm.switchWithoutSaving()
        assertEquals("B" to UnsavedChanges.Drop, repository.switches.last())
        assertEquals(null to "B", content.unsaved to content.switchingTo)
        answer.complete(PresetSwitch.Done)
        assertTrue(notices.isEmpty())
    }

    @Test
    fun `Save a copy and switch keeps the sheet open until the copy is saved, and shows a failure there`() = test {
        openSheet()
        val failing = holdSwitch()
        vm.saveCopyAndSwitch()
        vm.saveCopyAndSwitch()
        vm.switchWithoutSaving()
        assertEquals(2, repository.switches.size)
        assertEquals("B" to UnsavedChanges.SaveCopy, repository.switches.last())
        assertTrue(content.unsaved!!.isSavingCopy)
        failing.complete(PresetSwitch.CopyFailed)
        assertEquals(UnsavedSheet("B", copyFailed = true), content.unsaved)

        repository.switchAnswer = CompletableDeferred(PresetSwitch.Done)
        vm.saveCopyAndSwitch()
        assertNull(content.unsaved)
        assertTrue(notices.isEmpty())
    }

    @Test
    fun `a sheet closed while its copy is saved leaves a notice when that fails`() = test {
        openSheet()
        val answer = holdSwitch()
        vm.saveCopyAndSwitch()
        vm.dismissUnsaved()
        assertEquals(null to "B", content.unsaved to content.switchingTo)
        answer.complete(PresetSwitch.CopyFailed)
        assertNull(content.unsaved)
        assertEquals(listOf(PresetsNotice.CopyFailed), notices)
    }

    @Test
    fun `the sheet closes when its preset is gone or in use, and when the page loads again`() = test {
        val changes = listOf<() -> Unit>(
            { repository.presets.value = Presets(listOf("A", "C"), "A") },
            { repository.presets.value = Presets(listOf("A", "B", "C"), "B") },
            { repository.pageState.value = PageState.Loading }
        )
        changes.forEach { change ->
            repository.presets.value = Presets(listOf("A", "B", "C"), "A")
            repository.pageState.value = PageState.Ready
            openSheet()
            change()
            assertNull(content.unsaved)
        }
    }

    @Test
    fun `the sheet stays when another preset is added`() = test {
        openSheet()
        repository.presets.value = Presets(listOf("A", "B", "C", "D"), "A")
        assertEquals(UnsavedSheet("B"), content.unsaved)
    }

    @Test
    fun `a rename checks the name first`() = test(Presets(listOf("Alpha", "Beta"), "Alpha")) {
        vm.startRename("Alpha")
        assertFalse(content.canSaveName)
        assertNull(content.nameError)
        listOf("" to PresetNameError.Empty, "beta" to PresetNameError.Taken, "ALPHA" to PresetNameError.OnlyCaseOrAccents).forEach { (name, error) ->
            vm.setName(name)
            assertEquals(error, content.nameError)
            vm.saveName()
        }
        assertTrue(repository.renames.isEmpty())
        vm.setName(" Gamma ")
        vm.saveName()
        assertEquals(listOf("Alpha" to "Gamma"), repository.renames)
        assertNull(content.renaming)
        assertTrue(notices.isEmpty())
    }

    @Test
    fun `while a rename runs nothing else does, and the dialog stays though the old name is gone`() = test {
        val answer = holdRename()
        vm.startRename("B")
        vm.setName("D")
        vm.saveName()
        vm.saveName()
        vm.setName("E")
        vm.dismissRename()
        vm.use("C")
        repository.presets.value = Presets(listOf("A", "D", "C"), "A")
        assertEquals(RenameDialog("B", "D", isSaving = true), content.renaming)
        assertEquals(1 to 0, repository.renames.size to repository.switches.size)
        answer.complete(PresetRename.Done)
        assertNull(content.renaming)
    }

    @Test
    fun `each way a rename can fail shows in the dialog or as a message`() = test {
        fun rename(outcome: PresetRename): RenameDialog? {
            repository.renameAnswer = CompletableDeferred(outcome)
            vm.startRename("B")
            vm.setName("D")
            vm.saveName()
            return content.renaming
        }
        assertEquals(RenameDialog("B", "D", failed = true), rename(PresetRename.Failed))
        vm.setName("DD")
        assertFalse(content.renaming!!.failed)
        assertEquals(RenameDialog("B", "D", refusal = PresetNameError.Taken), rename(PresetRename.NameRefused(PresetNameError.Taken)))
        assertEquals(PresetNameError.Taken, content.nameError)
        vm.setName("DD")
        assertNull(content.nameError)
        assertEquals(RenameDialog("B", "D"), rename(PresetRename.Refused))
        assertNull(rename(PresetRename.BothThere))
        assertNull(rename(PresetRename.Unknown))
        assertEquals(listOf(PresetsNotice.BothThere, PresetsNotice.NoAnswer), notices)
    }

    @Test
    fun `the dialog closes when its preset is gone`() = test {
        vm.startRename("B")
        repository.presets.value = Presets(listOf("A", "C"), "A")
        assertNull(content.renaming)
    }
}
