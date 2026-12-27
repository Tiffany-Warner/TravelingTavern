package com.tiffles.travelingtavern.ui.characters.create

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeCharacterDraftRepository
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.FakeTokenCounter
import com.tiffles.travelingtavern.domain.FakeUnsavedCharacterRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.usecase.characters.GetDraftBlockerUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

/** The question about a card's own lorebook, right after an import. */
@OptIn(ExperimentalCoroutinesApi::class)
class CardLorebookOfferTest {

    private val repository = FakeCharacterRepository().apply {
        card = CharacterCard(name = "Wren", lorebookEntries = 3)
        characters.value = listOf(character("Wren"))
    }
    private val lorebooks: LorebookRepository = mockk(relaxUnitFun = true)

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun handle(imported: Boolean = true) = SavedStateHandle(
        mapOf(
            Routes.FullScreen.EditCharacter.ARG_CHARACTER_ID to "Wren.png",
            Routes.FullScreen.EditCharacter.ARG_IMPORTED to imported
        )
    )

    private fun TestScope.viewModel(saved: SavedStateHandle) = CreateCharacterViewModel(
        repository, FakeTokenCounter(), FakeUnsavedCharacterRepository(), lorebooks, FakeCharacterDraftRepository(),
        GetDraftBlockerUseCase(FakeApiConnectionRepository(), FakeMemoryBooksRepository(), FakeSummariesRepository()),
        testTimeSource, saved
    ).also { runCurrent() }

    private val CreateCharacterViewModel.offer get() = uiState.value.cardLorebook

    @Test
    fun `asked only straight after an import and only with entries`() = runTest {
        assertEquals(CardLorebookOffer(entries = 3), viewModel(handle()).offer)
        assertNull(viewModel(handle(imported = false)).offer)
        repository.card = CharacterCard(name = "Wren")
        assertNull(viewModel(handle()).offer)
    }

    @Test
    fun `Not now adds nothing and isn't asked again`() = runTest {
        val saved = handle()
        val viewModel = viewModel(saved)
        viewModel.skipCardLorebook()
        assertNull(viewModel.offer)
        assertNull(viewModel(saved).offer)
        coVerify(exactly = 0) { lorebooks.addCardLorebook(any(), any()) }
    }

    @Test
    fun `adding closes the question and leaves the form as typed`() = runTest {
        val answer = CompletableDeferred<Result<Unit>>()
        coEvery { lorebooks.addCardLorebook("Wren.png", false) } coAnswers { answer.await() }
        val viewModel = viewModel(handle())
        val form = viewModel.uiState.value.form
        viewModel.addCardLorebook()
        viewModel.addCardLorebook()
        runCurrent()
        assertEquals(CardLorebookOffer(entries = 3, isAdding = true), viewModel.offer)
        viewModel.skipCardLorebook()
        assertEquals(CardLorebookOffer(entries = 3, isAdding = true), viewModel.offer)
        answer.complete(Result.success(Unit))
        runCurrent()
        assertNull(viewModel.offer)
        assertEquals(form, viewModel.uiState.value.form)
        coVerify(exactly = 1) { lorebooks.addCardLorebook(any(), any()) }
    }

    @Test
    fun `a retry says it is one, also after Android closed the app`() = runTest {
        coEvery { lorebooks.addCardLorebook(any(), any()) } returns Result.failure(Exception("failed"))
        val saved = handle()
        val viewModel = viewModel(saved)
        viewModel.addCardLorebook()
        runCurrent()
        assertEquals(CardLorebookOffer(entries = 3, hasFailed = true), viewModel.offer)
        coEvery { lorebooks.addCardLorebook("Wren.png", true) } returns Result.success(Unit)
        val reopened = viewModel(saved)
        reopened.addCardLorebook()
        runCurrent()
        assertNull(reopened.offer)
        coVerify(exactly = 1) { lorebooks.addCardLorebook("Wren.png", false) }
        coVerify(exactly = 1) { lorebooks.addCardLorebook("Wren.png", true) }
    }

    @Test
    fun `the card is read once SillyTavern lists the new character`() = runTest {
        repository.characters.value = listOf(character("Ash"))
        val viewModel = viewModel(handle())
        advanceTimeBy(40.seconds)
        assertEquals(CardLoad.Loading, viewModel.uiState.value.load)
        assertEquals(emptyList<String>(), repository.loadedCards)
        repository.characters.value = listOf(character("Ash"), character("Wren"))
        runCurrent()
        assertEquals(CardLoad.Loaded, viewModel.uiState.value.load)
        assertEquals(0, repository.refreshCalls)
    }

    @Test
    fun `Not now after a failure stops what may still be going on`() = runTest {
        coEvery { lorebooks.addCardLorebook(any(), any()) } returns Result.failure(Exception("failed"))
        val viewModel = viewModel(handle())
        viewModel.addCardLorebook()
        runCurrent()
        viewModel.skipCardLorebook()
        runCurrent()
        coVerify(exactly = 1) { lorebooks.stopAddingCardLorebook() }
        assertNull(viewModel.offer)
    }

    @Test
    fun `Retry after a failed load reads the characters again first`() = runTest {
        repository.characters.value = null
        repository.card = null
        val viewModel = viewModel(handle())
        advanceTimeBy(61.seconds)
        assertEquals(CardLoad.Failed, viewModel.uiState.value.load)
        repository.card = CharacterCard(name = "Wren", lorebookEntries = 1)
        viewModel.retryLoad()
        runCurrent()
        assertEquals(1, repository.refreshCalls)
        repository.characters.value = listOf(character("Wren"))
        runCurrent()
        assertEquals(CardLorebookOffer(entries = 1), viewModel.offer)
    }
}
