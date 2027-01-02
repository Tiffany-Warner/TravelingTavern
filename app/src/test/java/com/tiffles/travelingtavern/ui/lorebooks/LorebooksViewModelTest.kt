package com.tiffles.travelingtavern.ui.lorebooks

import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeLorebookImportRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookAdd
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFileResult
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFilter
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookImportFailure
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.usecase.lorebooks.CreateLorebookUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.FilterLorebooksUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.LorebookNameCheck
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
class LorebooksViewModelTest {

    private val lorebooks = FakeLorebookRepository()
    private val characters = FakeCharacterRepository()
    private val imports = FakeLorebookImportRepository()
    private lateinit var viewModel: LorebooksViewModel

    private val seraphina = character("Seraphina")

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = LorebooksViewModel(
            GetLorebooksUseCase(lorebooks, characters),
            FilterLorebooksUseCase(),
            CreateLorebookUseCase(lorebooks),
            lorebooks,
            imports
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.collectState() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    private fun library() {
        characters.characters.value = listOf(seraphina)
        lorebooks.lorebooks.value = listOf(
            lorebook("Eldoria", characterIds = listOf(seraphina.id)),
            lorebook("Rules", global = true),
            lorebook("Old notes")
        )
    }

    private val success get() = viewModel.uiState.value as LorebooksUiState.Success

    @Test
    fun `loading, then empty, and a page error wins`() = runTest {
        collectState()
        assertEquals(LorebooksUiState.Loading, viewModel.uiState.value)

        characters.characters.value = emptyList()
        lorebooks.lorebooks.value = emptyList()
        assertEquals(LorebooksUiState.Empty, viewModel.uiState.value)

        lorebooks.pageState.value = PageState.Error(PageError.Unreachable)
        assertEquals(LorebooksUiState.Error(PageError.Unreachable), viewModel.uiState.value)
    }

    @Test
    fun `chips and search filter the grid, and clear filters resets both`() = runTest {
        collectState()
        library()
        assertEquals(3, success.cards.size)
        assertEquals(listOf(seraphina), success.filterCharacters)

        viewModel.setFilter(LorebookFilter.Unused)
        assertEquals(listOf("Old notes"), success.cards.map { it.lorebook.name })

        viewModel.setFilter(LorebookFilter.All)
        viewModel.setQuery("sera")
        assertEquals(listOf("Eldoria"), success.cards.map { it.lorebook.name })

        viewModel.setFilter(LorebookFilter.Unused)
        viewModel.clearFilters()
        assertEquals(3, success.cards.size)
        assertEquals("", viewModel.searchQuery.value)
    }

    @Test
    fun `character filter shows the character, and clears itself once they have no lorebook`() = runTest {
        collectState()
        library()

        viewModel.setFilter(LorebookFilter.Character(seraphina.id))
        assertEquals(seraphina, success.selectedCharacter)
        assertEquals(listOf("Eldoria"), success.cards.map { it.lorebook.name })

        lorebooks.lorebooks.value = listOf(lorebook("Rules", global = true))
        assertEquals(LorebookFilter.All, success.filter)
        assertNull(success.selectedCharacter)
    }

    @Test
    fun `create checks the name as it is typed`() = runTest {
        collectState()
        library()
        viewModel.startCreate()
        assertFalse(viewModel.createState.value.canCreate)

        viewModel.setCreateName("eldoria")
        assertEquals(LorebookNameCheck.Taken, viewModel.createState.value.check)
        assertFalse(viewModel.createState.value.canCreate)

        viewModel.setCreateName("Kingdoms")
        assertTrue(viewModel.createState.value.canCreate)
    }

    @Test
    fun `the sheet for a new lorebook opens with an empty name, also after one was typed and not used`() = runTest {
        viewModel.startCreate()
        viewModel.setCreateName("Kingdoms")

        viewModel.startCreate()

        assertEquals("", viewModel.createState.value.name)
    }

    @Test
    fun `a successful create opens the new lorebook`() = runTest {
        collectState()
        library()
        val opened = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.openLorebook.collect { opened += it } }
        viewModel.onScreenShown()

        viewModel.setCreateName("Kingdoms")
        viewModel.create()

        assertEquals(listOf("Kingdoms"), lorebooks.created)
        assertEquals(listOf("Kingdoms"), opened)
        assertEquals(CreateLorebookState(), viewModel.createState.value)
    }

    @Test
    fun `a create that ends after leaving the tab doesn't open the lorebook on return`() = runTest {
        collectState()
        library()
        viewModel.onScreenShown()
        val gate = CompletableDeferred<Unit>()
        lorebooks.actionGate = gate
        viewModel.setCreateName("Kingdoms")
        viewModel.create()

        viewModel.onScreenLeft()
        gate.complete(Unit)
        viewModel.onScreenShown()
        val opened = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.openLorebook.collect { opened += it } }

        assertEquals(listOf("Kingdoms"), lorebooks.created)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `a lorebook to open that the screen didn't take before leaving is dropped`() = runTest {
        collectState()
        library()
        viewModel.onScreenShown()
        viewModel.setCreateName("Kingdoms")
        viewModel.create()

        viewModel.onScreenLeft()
        viewModel.onScreenShown()
        val opened = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.openLorebook.collect { opened += it } }

        assertTrue(opened.isEmpty())
    }

    @Test
    fun `a create that ends while the screen is showing but not collecting (a rotation) still opens it`() = runTest {
        collectState()
        library()
        viewModel.onScreenShown()
        viewModel.setCreateName("Kingdoms")
        viewModel.create()

        val opened = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.openLorebook.collect { opened += it } }

        assertEquals(listOf("Kingdoms"), opened)
    }

    @Test
    fun `SillyTavern refusing the name shows Taken, other failures show failed`() = runTest {
        collectState()
        library()

        lorebooks.failure = LorebookFailure.NameTaken
        viewModel.setCreateName("Kingdoms")
        viewModel.create()
        assertEquals(LorebookNameCheck.Taken, viewModel.createState.value.check)

        lorebooks.failure = LorebookFailure.Failed
        viewModel.setCreateName("Kingdoms 2")
        viewModel.create()
        assertTrue(viewModel.createState.value.failed)
        assertFalse(viewModel.createState.value.isCreating)
    }

    @Test
    fun `a create that may have saved says so, not failed, until the name changes`() = runTest {
        collectState()
        library()

        lorebooks.failure = LorebookFailure.MaybeSaved
        viewModel.setCreateName("Kingdoms")
        viewModel.create()
        assertTrue(viewModel.createState.value.maybeSaved)
        assertFalse(viewModel.createState.value.failed)
        assertFalse(viewModel.createState.value.isCreating)

        viewModel.setCreateName("Kingdoms 2")
        assertFalse(viewModel.createState.value.maybeSaved)
    }

    @Test
    fun `pull to refresh shows the indicator until the repository answers and ignores repeats`() = runTest {
        val gate = CompletableDeferred<Unit>()
        lorebooks.refreshGate = gate

        viewModel.refresh()
        viewModel.refresh()
        assertTrue(viewModel.isRefreshing.value)
        assertEquals(1, lorebooks.refreshCalls)

        gate.complete(Unit)
        assertFalse(viewModel.isRefreshing.value)
    }

    // ---- Import

    private val importer get() = viewModel.importer
    private val naming get() = importer.step.value as AddLorebookStep.Naming

    private fun pick(name: String) {
        imports.read = LorebookFileResult.Read(LorebookFile(name, ByteArray(2), entryCount = 3, isCardFormat = false))
        importer.open("content://x", "Lorebook")
    }

    private fun TestScope.opened(): List<String> = mutableListOf<String>().also { opened ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.openLorebook.collect { opened += it } }
    }

    @Test
    fun `a picked file asks for its name, and a taken one says so until the name changes`() = runTest {
        library()
        importer.choose()
        assertEquals(AddLorebookStep.Choosing, importer.step.value)
        importer.close()

        pick("eldoria.json")
        assertEquals("eldoria (2)" to "Eldoria", naming.name to naming.taken)
        importer.setName("eldoria (2)")
        assertEquals("Eldoria", naming.taken)
        importer.setName("Eldoria 2")
        assertNull(naming.taken)
        assertTrue(imports.added.isEmpty())
    }

    @Test
    fun `the typed name is checked as SillyTavern would save it, also when the list changes`() = runTest {
        library()
        pick("New.json")
        mapOf(
            "New" to LorebookNameCheck.Ok, " " to LorebookNameCheck.Empty, "???" to LorebookNameCheck.Empty,
            "ELDORIA" to LorebookNameCheck.Taken, "Rules?" to LorebookNameCheck.Taken
        ).forEach { (name, check) ->
            importer.setName(name)
            assertEquals(name, check, viewModel.importNameCheck.value)
        }
        importer.setName("Later")
        lorebooks.lorebooks.value = listOf(lorebook("Later"))
        assertEquals(LorebookNameCheck.Taken, viewModel.importNameCheck.value)
    }

    @Test
    fun `an import is sent once and opens under the name it was saved as`() = runTest {
        library()
        viewModel.onScreenShown()
        val opened = opened()
        imports.gate = CompletableDeferred<Unit>().also { it.complete(Unit) }
        imports.result = LorebookAdd.Added("New (2)")
        pick("New.json")
        imports.gate = CompletableDeferred()
        importer.import()
        importer.import()
        importer.open("content://y", "Lorebook")
        assertEquals(AddLorebookStep.Importing, importer.step.value)

        imports.gate!!.complete(Unit)
        assertEquals(listOf("New"), imports.added)
        assertEquals(listOf("content://x"), imports.reads)
        assertEquals(listOf("New (2)"), opened)
        assertNull(importer.step.value)
    }

    @Test
    fun `an import that ends after the user left doesn't open`() = runTest {
        viewModel.onScreenShown()
        imports.gate = null
        pick("New.json")
        imports.gate = CompletableDeferred()
        importer.import()
        viewModel.onScreenLeft()
        imports.gate!!.complete(Unit)
        viewModel.onScreenShown()

        assertTrue(opened().isEmpty())
        assertNull(importer.step.value)
    }

    @Test
    fun `failures stay in the sheet, a refusal closes it, and closing stops the import`() = runTest {
        importer.open("content://x", "Lorebook")
        assertEquals(AddLorebookStep.Failed(LorebookImportFailure.Unreadable), importer.step.value)

        imports.result = LorebookAdd.Failed(LorebookImportFailure.MaybeAdded)
        pick("New.json")
        importer.import()
        assertEquals(AddLorebookStep.Failed(LorebookImportFailure.MaybeAdded), importer.step.value)

        imports.result = LorebookAdd.Refused
        pick("New.json")
        importer.import()
        assertNull(importer.step.value)

        viewModel.onScreenShown()
        val opened = opened()
        imports.result = null
        pick("New.json")
        imports.gate = CompletableDeferred()
        importer.import()
        importer.close()
        imports.gate!!.complete(Unit)
        assertTrue(opened.isEmpty())
        assertNull(importer.step.value)
    }

    @Test
    fun `a second tap on Create while it runs makes one lorebook`() = runTest {
        collectState()
        library()
        lorebooks.actionGate = CompletableDeferred()
        viewModel.setCreateName("Kingdoms")

        viewModel.create()
        viewModel.create()
        lorebooks.actionGate!!.complete(Unit)

        assertEquals(listOf("Kingdoms"), lorebooks.created)
    }
}
