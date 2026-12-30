package com.tiffles.travelingtavern.ui.characters.list

import com.tiffles.travelingtavern.domain.FakeCharacterImportRepository
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportFailure
import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportResult
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.usecase.characters.GetCharacterLibraryUseCase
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The + on Characters and importing a card from it. */
@OptIn(ExperimentalCoroutinesApi::class)
class ImportCardTest {

    private val repository = FakeCharacterRepository()
    private val importer = FakeCharacterImportRepository()
    private lateinit var viewModel: CharactersViewModel
    private val opened = mutableListOf<String>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = CharactersViewModel(GetCharacterLibraryUseCase(repository), repository, importer)
        viewModel.onScreenShown()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.collect() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.addState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.imported.collect { opened += it } }
    }

    private val step get() = viewModel.addState.value.step

    @Test
    fun `the sheet opens and closes, and import is off while a reply is written`() = runTest {
        collect()
        viewModel.onAdd()
        assertEquals(AddCharacterState(AddCharacterStep.Choosing, canImport = true), viewModel.addState.value)
        repository.generatingChat.value = ChatRef("Ash.png", "chat")
        assertEquals(AddCharacterState(AddCharacterStep.Choosing, canImport = false), viewModel.addState.value)
        viewModel.onDismissAdd()
        assertNull(step)
    }

    @Test
    fun `an imported character opens once and the sheet closes`() = runTest {
        collect()
        viewModel.onAdd()
        viewModel.importCard("content://a")
        viewModel.importCard("content://b")
        viewModel.onDismissAdd()
        assertEquals(AddCharacterStep.Importing, step)
        importer.end.complete(CardImportResult.Imported("Wren.png"))
        assertEquals(listOf("content://a"), importer.imported)
        assertEquals(listOf("Wren.png"), opened)
        assertNull(step)
    }

    @Test
    fun `a failure stays in the sheet until another file or Close`() = runTest {
        collect()
        viewModel.importCard("content://a")
        importer.end.complete(CardImportResult.Failed(CardImportFailure.NoCharacter))
        assertEquals(AddCharacterStep.ImportFailed(CardImportFailure.NoCharacter), step)
        importer.end = CompletableDeferred()
        viewModel.importCard("content://b")
        assertEquals(AddCharacterStep.Importing, step)
        importer.end.complete(CardImportResult.Failed(CardImportFailure.TooBig))
        viewModel.onDismissAdd()
        assertNull(step)
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun `cancel closes the sheet and opens nothing`() = runTest {
        collect()
        viewModel.importCard("content://a")
        viewModel.cancelImport()
        assertNull(step)
        importer.end.complete(CardImportResult.Imported("Wren.png"))
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun `an import that ends after leaving the screen doesn't open its character`() = runTest {
        collect()
        viewModel.importCard("content://a")
        viewModel.onScreenLeft()
        importer.end.complete(CardImportResult.Imported("Wren.png"))
        viewModel.onScreenShown()
        assertEquals(emptyList<String>(), opened)
        assertNull(step)
    }

    @Test
    fun `a card that would replace expression pictures asks first, and Import anyway sends the same file`() = runTest {
        collect()
        viewModel.importCard("content://a")
        importer.end.complete(CardImportResult.ReplacesExpressions("Mira"))
        assertEquals(AddCharacterStep.ReplacesExpressions("content://a", "Mira"), step)
        assertEquals(emptyList<String>(), importer.replacing)

        importer.end = CompletableDeferred()
        viewModel.importAnyway()
        assertEquals(AddCharacterStep.Importing, step)
        importer.end.complete(CardImportResult.Imported("Mira1.png"))
        assertEquals(listOf("content://a"), importer.replacing)
        assertEquals(listOf("Mira1.png"), opened)
    }
}
