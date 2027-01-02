package com.tiffles.travelingtavern.ui.characters.list

import com.tiffles.travelingtavern.domain.FakeCharacterImportRepository
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterException
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterFailure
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CharactersViewModelTest {

    private val repository = FakeCharacterRepository()
    private lateinit var viewModel: CharactersViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = CharactersViewModel(GetCharacterLibraryUseCase(repository), repository, FakeCharacterImportRepository())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.collectState() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    @Test
    fun `loading until the library arrives`() = runTest {
        collectState()
        assertEquals(CharactersUiState.Loading, viewModel.uiState.value)
    }

    @Test
    fun `a server without characters shows the empty state`() = runTest {
        collectState()
        repository.characters.value = emptyList()

        assertEquals(CharactersUiState.Empty, viewModel.uiState.value)
    }

    @Test
    fun `query filters the grid and a search with no matches is not Empty`() = runTest {
        collectState()
        repository.characters.value = listOf(character("Seraphina"), character("Bob"))

        viewModel.setQuery("bo")
        assertEquals(CharactersUiState.Success(listOf(character("Bob")), "bo"), viewModel.uiState.value)
        assertEquals("bo", viewModel.searchQuery.value)

        viewModel.setQuery("zed")
        assertEquals(CharactersUiState.Success(emptyList(), "zed"), viewModel.uiState.value)
    }

    @Test
    fun `a page error wins over the library`() = runTest {
        collectState()
        repository.characters.value = listOf(character("Bob"))
        repository.pageState.value = PageState.Error(PageError.Unreachable)

        assertEquals(CharactersUiState.Error(PageError.Unreachable), viewModel.uiState.value)
    }

    @Test
    fun `pull to refresh shows the indicator until the repository answers and ignores repeats`() = runTest {
        val gate = CompletableDeferred<Unit>()
        repository.refreshGate = gate

        viewModel.refresh()
        viewModel.refresh()
        assertTrue(viewModel.isRefreshing.value)
        assertEquals(1, repository.refreshCalls)

        gate.complete(Unit)
        assertFalse(viewModel.isRefreshing.value)
    }

    @Test
    fun `retry reloads the page`() {
        viewModel.retry()
        assertEquals(1, repository.retryCalls)
    }

    // -- Delete character

    private val ash = character("Ash")

    private fun TestScope.collectOptions(): List<CharactersEvent> {
        val events = mutableListOf<CharactersEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.optionsState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.collect { events += it } }
        return events
    }

    private fun options() = viewModel.optionsState.value

    @Test
    fun `long press opens the sheet, and Delete character swaps it for the confirmation`() = runTest {
        collectOptions()
        viewModel.onCharacterLongPress(ash)
        assertEquals(CharacterOptionsState(optionsFor = ash), options())

        viewModel.onDelete()

        assertEquals(CharacterOptionsState(confirmDeleteFor = ash), options())
        assertTrue(repository.deletedCharacters.isEmpty())
    }

    @Test
    fun `Cancel deletes nothing`() = runTest {
        collectOptions()
        viewModel.onCharacterLongPress(ash)
        viewModel.onDelete()

        viewModel.onDismissDelete()

        assertEquals(CharacterOptionsState(), options())
        assertTrue(repository.deletedCharacters.isEmpty())
    }

    @Test
    fun `Delete works with the dialog held, then closes it without a snackbar`() = runTest {
        val events = collectOptions()
        val gate = CompletableDeferred<Unit>()
        repository.deleteCharacterGate = gate
        viewModel.onCharacterLongPress(ash)
        viewModel.onDelete()

        viewModel.onConfirmDelete()
        assertEquals(CharacterOptionsState(confirmDeleteFor = ash, isDeleting = true), options())
        viewModel.onDismissDelete() // ignored while deleting
        viewModel.onConfirmDelete() // no second delete
        assertEquals(listOf("Ash.png"), repository.deletedCharacters)

        gate.complete(Unit)
        assertEquals(CharacterOptionsState(), options())
        assertTrue(events.isEmpty())
    }

    @Test
    fun `while a reply generates, Delete is disabled in the sheet and the dialog`() = runTest {
        collectOptions()
        repository.generatingChat.value = ChatRef("Bob.png", "Bob - 1")
        viewModel.onCharacterLongPress(ash)
        assertFalse(options().canDelete)
        viewModel.onDelete()
        assertEquals(ash, options().optionsFor)
        assertNull(options().confirmDeleteFor)

        repository.generatingChat.value = null
        viewModel.onDelete()
        repository.generatingChat.value = ChatRef("Bob.png", "Bob - 1")
        viewModel.onConfirmDelete()

        assertFalse(options().canDelete)
        assertTrue(repository.deletedCharacters.isEmpty())
    }

    @Test
    fun `a failed delete names the character, a busy chat asks to wait, and a lease refusal shows nothing`() = runTest {
        val events = collectOptions()
        repository.deleteFailure = DeleteCharacterException(DeleteCharacterFailure.Failed, "failed")
        viewModel.onCharacterLongPress(ash)
        viewModel.onDelete()
        viewModel.onConfirmDelete()

        repository.deleteFailure = DeleteCharacterException(DeleteCharacterFailure.Busy, "busy")
        viewModel.onCharacterLongPress(ash)
        viewModel.onDelete()
        viewModel.onConfirmDelete()

        repository.deleteFailure = DeleteCharacterException(DeleteCharacterFailure.ChatLoading, "loading")
        viewModel.onCharacterLongPress(ash)
        viewModel.onDelete()
        viewModel.onConfirmDelete()

        repository.deleteFailure = DeleteCharacterException(DeleteCharacterFailure.Refused, "refused") // the scrim says why
        viewModel.onCharacterLongPress(ash)
        viewModel.onDelete()
        viewModel.onConfirmDelete()

        assertEquals(
            listOf(CharactersEvent.DeleteFailed("Ash", busy = false), CharactersEvent.DeleteFailed("Ash", busy = true), CharactersEvent.ChatLoading),
            events
        )
        assertEquals(CharacterOptionsState(), options())
    }
}
