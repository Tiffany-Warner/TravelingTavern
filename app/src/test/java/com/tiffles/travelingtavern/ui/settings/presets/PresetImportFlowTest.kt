package com.tiffles.travelingtavern.ui.settings.presets

import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakePresetImportRepository
import com.tiffles.travelingtavern.domain.FakePresetRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.presets.PresetAdd
import com.tiffles.travelingtavern.domain.model.presets.PresetFile
import com.tiffles.travelingtavern.domain.model.presets.PresetFileResult
import com.tiffles.travelingtavern.domain.model.presets.PresetImportFailure
import com.tiffles.travelingtavern.domain.model.presets.PresetNameError
import com.tiffles.travelingtavern.domain.model.presets.PresetRules
import com.tiffles.travelingtavern.domain.model.presets.PresetSwitch
import com.tiffles.travelingtavern.domain.model.presets.Presets
import com.tiffles.travelingtavern.domain.model.presets.RuleChange
import com.tiffles.travelingtavern.domain.model.presets.RuleEffect
import com.tiffles.travelingtavern.domain.model.presets.RulesState
import com.tiffles.travelingtavern.domain.model.presets.SavedRules
import com.tiffles.travelingtavern.domain.model.presets.TextRule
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

/** Importing a preset and its text rules, on the Presets screen. */
@OptIn(ExperimentalCoroutinesApi::class)
class PresetImportFlowTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakePresetRepository()
    private val imports = FakePresetImportRepository()
    private val connections = FakeApiConnectionRepository()
    private val notices = mutableListOf<PresetsNotice>()
    private val rules = PresetRules(listOf(TextRule("Hide", RuleChange.Removes, emptyList(), RuleEffect.Shown)))
    private val file = PresetFile("default.json", ByteArray(1), rules)
    private lateinit var vm: PresetsViewModel

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        repository.presets.value = Presets(listOf("Default", "B"), "Default", rules = mapOf("B" to RulesState(1, on = false)))
        imports.readAnswer = CompletableDeferred(PresetFileResult.Read(file))
        vm = PresetsViewModel(repository, imports, IsGeneratingUseCase(connections, FakeMemoryBooksRepository(), FakeSummariesRepository()))
        backgroundScope.launch { vm.uiState.collect {} }
        backgroundScope.launch { vm.notices.collect { notices += it } }
        body()
    }

    private val content get() = vm.uiState.value as PresetsUiState.Content
    private val naming get() = content.importing as ImportStep.Naming
    private val rulesPage get() = content.rulesPage as TextRulesUiState.Content

    private fun import() = vm.importFile("content://x", "Imported preset")
    private fun willAdd(result: PresetAdd) { imports.addAnswer = CompletableDeferred(result) }

    @Test
    fun `a file opens the sheet with a free name and its rules off, and nothing is sent`() = test {
        val answer = CompletableDeferred<PresetFileResult>()
        imports.readAnswer = answer
        import()
        assertEquals(ImportStep.Opening, content.importing)
        assertFalse(content.canChange)
        import()
        answer.complete(PresetFileResult.Read(file))
        assertEquals(ImportStep.Naming(file, "default (2)"), naming)
        assertTrue(content.canAdd)
        vm.closeImport()
        assertNull(content.importing)
        assertTrue(imports.adds.isEmpty())
    }

    @Test
    fun `a file that can't be used shows the reason`() = test {
        PresetImportFailure.entries.forEach {
            imports.readAnswer = CompletableDeferred(PresetFileResult.Failed(it))
            import()
            assertEquals(ImportStep.Failed(it), content.importing)
        }
        vm.closeImport()
        assertNull(content.importing)
    }

    @Test
    fun `an empty or taken name adds nothing`() = test {
        import()
        listOf(" " to PresetNameError.Empty, "b" to PresetNameError.Taken).forEach { (name, error) ->
            vm.setImportName(name)
            assertEquals(error, content.importNameError)
            vm.addImport(use = true)
        }
        assertTrue(imports.adds.isEmpty())
        vm.setImportName("New")
        repository.presets.value = Presets(listOf("Default", "new"), "Default")
        assertEquals(PresetNameError.Taken, content.importNameError)
    }

    @Test
    fun `Only add it adds the preset without using it, and names it as SillyTavern saved it`() = test {
        willAdd(PresetAdd.Added("Mine (2)"))
        import()
        vm.setImportName(" Mine ")
        vm.setRulesOn(true)
        vm.addImport(use = false)
        assertEquals(listOf("Mine" to true), imports.adds)
        assertNull(content.importing)
        assertTrue(repository.switches.isEmpty())
        assertEquals(listOf(PresetsNotice.Added("Mine (2)")), notices)
    }

    @Test
    fun `adding and using it switches to the name SillyTavern saved, once`() = test {
        val added = CompletableDeferred<PresetAdd>()
        imports.addAnswer = added
        import()
        vm.addImport(use = true)
        assertEquals(ImportStep.Adding, content.importing)
        vm.addImport(use = true)
        import()
        vm.use("B")
        added.complete(PresetAdd.Added("default (3)"))
        assertEquals(listOf("default (2)" to false), imports.adds)
        assertEquals(listOf<Pair<String, UnsavedChanges?>>("default (3)" to null), repository.switches)
        assertNull(content.importing)
        assertTrue(notices.isEmpty())
    }

    @Test
    fun `a preset that was added but couldn't be switched to says so`() = test {
        listOf(PresetSwitch.Failed, PresetSwitch.Refused).forEach {
            willAdd(PresetAdd.Added("N"))
            repository.switchAnswer = CompletableDeferred(it)
            import()
            vm.addImport(use = true)
            assertEquals(PresetsNotice.AddedNotSwitched("N"), notices.last())
        }
        // An ordinary switch afterwards has its own words.
        repository.switchAnswer = CompletableDeferred(PresetSwitch.Failed)
        vm.use("B")
        assertEquals(PresetsNotice.SwitchFailed, notices.last())
    }

    @Test
    fun `adding and using a preset asks about unsaved changes, and says when the switch then fails`() = test {
        fun addWithUnsavedChanges() {
            willAdd(PresetAdd.Added("N"))
            repository.presets.value = Presets(listOf("Default", "B", "N"), "Default")
            repository.switchAnswer = CompletableDeferred(PresetSwitch.HasUnsavedChanges)
            import()
            vm.addImport(use = true)
            assertEquals(UnsavedSheet("N"), content.unsaved)
        }
        addWithUnsavedChanges()
        vm.dismissUnsaved()
        assertNull(content.unsaved)
        repository.switchAnswer = CompletableDeferred(PresetSwitch.Failed)
        vm.use("N")
        assertEquals(PresetsNotice.SwitchFailed, notices.last())

        addWithUnsavedChanges()
        repository.switchAnswer = CompletableDeferred(PresetSwitch.Failed)
        vm.switchWithoutSaving()
        assertEquals("N" to UnsavedChanges.Drop, repository.switches.last())
        assertEquals(PresetsNotice.AddedNotSwitched("N"), notices.last())
        assertEquals(2, imports.adds.size)
    }

    @Test
    fun `a failed add says why, and Cancel stops one`() = test {
        willAdd(PresetAdd.Failed(PresetImportFailure.NotAdded))
        import()
        vm.addImport(use = true)
        assertEquals(ImportStep.Failed(PresetImportFailure.NotAdded), content.importing)

        val slow = CompletableDeferred<PresetAdd>()
        imports.addAnswer = slow
        import()
        vm.addImport(use = true)
        vm.closeImport()
        slow.complete(PresetAdd.Added("N"))
        assertNull(content.importing)
        assertTrue(repository.switches.isEmpty())
        assertTrue(notices.isEmpty())

        willAdd(PresetAdd.Refused)
        import()
        vm.addImport(use = true)
        assertNull(content.importing)
    }

    @Test
    fun `nothing can be added while a reply is written`() = test {
        import()
        connections.generating.value = true
        assertFalse(content.canAdd)
        vm.addImport(use = true)
        assertTrue(imports.adds.isEmpty())
        assertEquals("default (2)", naming.name)
    }

    @Test
    fun `a page reload closes the import sheet, but not while the preset is being added`() = test {
        import()
        repository.pageState.value = PageState.Loading
        assertNull(content.importing)
        repository.pageState.value = PageState.Ready

        val added = CompletableDeferred<PresetAdd>()
        imports.addAnswer = added
        import()
        vm.addImport(use = false)
        repository.pageState.value = PageState.Error(PageError.Unreachable)
        repository.pageState.value = PageState.Ready
        assertEquals(ImportStep.Adding, content.importing)
        added.complete(PresetAdd.Failed(PresetImportFailure.MaybeAdded))
        assertEquals(ImportStep.Failed(PresetImportFailure.MaybeAdded), content.importing)
    }

    @Test
    fun `the file's text rules can be viewed and turned on, and going back keeps the typed name`() = test {
        import()
        vm.setImportName("Mine")
        vm.showImportRules()
        assertEquals(TextRulesUiState.Content(rules, on = false), rulesPage)
        vm.setRulesOn(true)
        assertTrue(rulesPage.on)
        vm.closeRules()
        assertNull(content.rulesPage)
        assertEquals(ImportStep.Naming(file, "Mine", useRules = true), naming)
        assertTrue(repository.rulesSet.isEmpty())
    }

    @Test
    fun `the rules page of a saved preset shows loading, a failure or the rules, and closes with its preset`() = test {
        vm.openRules("B")
        assertEquals(TextRulesUiState.LoadFailed, content.rulesPage)
        repository.rulesAnswer = CompletableDeferred()
        vm.retryRules()
        assertEquals(TextRulesUiState.Loading, content.rulesPage)
        repository.rulesAnswer.complete(SavedRules.Read(rules))
        assertEquals(TextRulesUiState.Content(rules, on = false), rulesPage)
        assertEquals(listOf("B", "B"), repository.rulesAsked)
        repository.presets.value = Presets(listOf("Default"), "Default")
        assertNull(content.rulesPage)
    }

    @Test
    fun `the switch changes a saved preset at once and ends where SillyTavern says`() = test {
        repository.rulesAnswer = CompletableDeferred(SavedRules.Read(rules))
        vm.openRules("B")
        val answer = CompletableDeferred<Boolean>()
        repository.rulesSetAnswer = answer
        vm.setRulesOn(true)
        vm.setRulesOn(false)
        assertEquals(listOf("B" to true), repository.rulesSet)
        assertTrue(rulesPage.on && rulesPage.isChanging)
        answer.complete(false)
        assertFalse(rulesPage.on || rulesPage.isChanging)
        assertEquals(listOf(PresetsNotice.RulesNotChanged), notices)

        connections.generating.value = true
        vm.setRulesOn(true)
        assertEquals(1, repository.rulesSet.size)
    }

    @Test
    fun `no other preset change can start while text rules are being switched, even after Back`() = test {
        repository.rulesAnswer = CompletableDeferred(SavedRules.Read(rules))
        repository.rulesSetAnswer = CompletableDeferred()
        vm.openRules("B")
        vm.setRulesOn(true)
        vm.closeRules()
        assertFalse(content.canChange)
        vm.use("B")
        assertTrue(repository.switches.isEmpty())
        repository.rulesSetAnswer.complete(true)
        assertTrue(content.canChange)
    }
}
