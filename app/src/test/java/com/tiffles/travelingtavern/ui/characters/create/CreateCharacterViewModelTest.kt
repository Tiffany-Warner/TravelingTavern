package com.tiffles.travelingtavern.ui.characters.create

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.data.repository.LastingSavesImpl
import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeCharacterDraftRepository
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.FakeTokenCounter
import com.tiffles.travelingtavern.domain.FakeUnsavedCharacterRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterChanges
import com.tiffles.travelingtavern.domain.model.characters.CharacterField
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.model.characters.ReminderFrom
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.CreateCharacterFailure
import com.tiffles.travelingtavern.domain.usecase.characters.GetDraftBlockerUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.testTimeSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalCoroutinesApi::class)
class CreateCharacterViewModelTest {

    // A 2:3 part, as the crop screen would frame it.
    private val framing = PhotoCrop(0.1f, 0f, 0.9f, 0.8f)

    private val repository = FakeCharacterRepository()
    private val page = FakePageRepository()
    private lateinit var lastingSaves: LastingSavesImpl
    private val tokenCounter = FakeTokenCounter()
    private val unsaved = FakeUnsavedCharacterRepository()
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(saved: SavedStateHandle = SavedStateHandle()) = CreateCharacterViewModel(
        repository,
        tokenCounter,
        unsaved,
        FakeLorebookRepository(),
        LastingSavesImpl(backgroundScope).also { lastingSaves = it },
        page,
        FakeCharacterDraftRepository(),
        GetDraftBlockerUseCase(FakeApiConnectionRepository(), FakeMemoryBooksRepository(), FakeSummariesRepository()),
        testTimeSource,
        saved
    ).also { runCurrent() }

    /** Edit mode: the route carries [characterId]. */
    private fun TestScope.editViewModel(characterId: String = "Ash.png") =
        viewModel(SavedStateHandle(mapOf(Routes.FullScreen.EditCharacter.ARG_CHARACTER_ID to characterId)))

    private fun TestScope.events(vm: CreateCharacterViewModel): MutableList<CreateCharacterEvent> {
        val events = mutableListOf<CreateCharacterEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.collect { events += it } }
        return events
    }

    private val fullCard = CharacterCard(
        name = "Ash", description = "A ranger.", firstMessage = "Hello there.", scenario = "A camp.", personality = "dry",
        reminder = "Never says why.", reminderDepth = "7", reminderFrom = ReminderFrom.Character, startInstructions = "Stay in the story.",
        endInstructions = "Short replies.", notes = "Made on a train.", tags = "ranger", madeBy = "me", version = "1",
        exampleChats = listOf("One."), otherGreetings = listOf("Two.")
    )

    private fun CreateCharacterViewModel.type(name: String = "", description: String = "", firstMessage: String = "") =
        update(CharacterCard(name = name, description = description, firstMessage = firstMessage))

    @Test
    fun `save is enabled only with a usable name`() = runTest(dispatcher) {
        val vm = viewModel()
        assertFalse(vm.uiState.value.canSave)

        vm.type(name = "   ")
        assertFalse(vm.uiState.value.canSave)
        vm.type(name = "???")
        assertFalse(vm.uiState.value.canSave)
        vm.type(name = "Ash")
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun `save is disabled while a reply generates`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.type(name = "Ash")

        repository.generatingChat.value = ChatRef("Bob.png", "Bob - 1")
        runCurrent()
        assertFalse(vm.uiState.value.canSave)
        vm.save()
        runCurrent()
        assertTrue(repository.createdCharacters.isEmpty())

        repository.generatingChat.value = null
        runCurrent()
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun `the saved-as hint shows what SillyTavern will keep`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.type(name = "Dr: Who?")
        assertEquals("Dr Who", vm.uiState.value.savedAs)
        vm.type(name = "Ash")
        assertNull(vm.uiState.value.savedAs)
    }

    @Test
    fun `while saving the form is read-only and save disabled, then the new chat opens`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        repository.createGate = CompletableDeferred()
        repository.createdAvatar = "Ash.png"
        vm.type(name = " Ash ", description = "A ranger.", firstMessage = "Hello {{user}}.")
        vm.setPicture("content://picked/1", framing)

        vm.save()
        runCurrent()
        assertTrue(vm.uiState.value.isSaving)
        assertFalse(vm.uiState.value.canSave)
        vm.save()
        vm.type(name = "Changed while saving")
        runCurrent()
        assertEquals(1, repository.createdCharacters.size)
        assertEquals(" Ash ", vm.uiState.value.form.name)

        repository.createGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(
            NewCharacter(CharacterCard(" Ash ", "A ranger.", "Hello {{user}}."), pictureUri = "content://picked/1", pictureCrop = framing),
            repository.createdCharacters.single()
        )
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.OpenChat("Ash.png")), events)
    }

    @Test
    fun `a failed create shows the inline error and keeps the inputs`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        repository.createdAvatar = null
        vm.type(name = "Ash", description = "A ranger.")

        vm.save()
        advanceUntilIdle()

        assertEquals(CreateCharacterError.Failed, vm.uiState.value.error)
        assertFalse(vm.uiState.value.isSaving)
        assertEquals(CharacterCard(name = "Ash", description = "A ranger."), vm.uiState.value.form)
        assertTrue(vm.uiState.value.canSave)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `an unanswered create says it may have been saved`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.createdAvatar = null
        repository.createFailure = CreateCharacterFailure.MaybeSaved
        vm.type(name = "Ash")

        vm.save()
        advanceUntilIdle()

        assertEquals(CreateCharacterError.MaybeSaved, vm.uiState.value.error)
    }

    @Test
    fun `Back after an unanswered create leaves at once and keeps the text`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.createdAvatar = null
        repository.createFailure = CreateCharacterFailure.MaybeSaved
        vm.type(name = "Ash")
        vm.save()
        advanceUntilIdle()

        vm.back()

        assertEquals(CreateCharacterEvent.Close, vm.events.first())
        assertFalse(vm.uiState.value.showDiscard)
        vm.keepUnsaved()
        assertEquals("Ash", unsaved.kept?.card?.name)
    }

    @Test
    fun `an unreadable picture shows the same inline error`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.createdAvatar = null
        repository.createFailure = CreateCharacterFailure.PictureUnreadable
        vm.type(name = "Ash")

        vm.save()
        advanceUntilIdle()

        assertEquals(CreateCharacterError.Failed, vm.uiState.value.error)
    }

    @Test
    fun `typing again clears the error`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.createdAvatar = null
        vm.type(name = "Ash")
        vm.save()
        advanceUntilIdle()

        vm.type(name = "Ash2")
        assertNull(vm.uiState.value.error)
    }

    @Test
    fun `back with nothing typed closes at once`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        vm.type(name = "  ")

        vm.back()

        assertFalse(vm.uiState.value.showDiscard)
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
    }

    @Test
    fun `back with something typed or a picture asks first`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)

        vm.type(firstMessage = "Hi")
        vm.back()
        assertTrue(vm.uiState.value.showDiscard)
        vm.keepEditing()
        assertFalse(vm.uiState.value.showDiscard)

        vm.type()
        vm.setPicture("content://picked/1", framing)
        vm.back()
        assertTrue(vm.uiState.value.showDiscard)
        vm.discard()

        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
    }

    @Test
    fun `back while saving leaves without asking`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        repository.createGate = CompletableDeferred()
        vm.type(name = "Ash")
        vm.save()
        runCurrent()

        vm.back()

        assertFalse(vm.uiState.value.showDiscard)
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
    }

    @Test
    fun `use default picture drops the pick and its framing`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setPicture("content://picked/1", framing)
        vm.clearPicture()
        assertNull(vm.uiState.value.pictureUri)
        assertEquals(PhotoCrop.Full, vm.uiState.value.pictureCrop)
        assertFalse(vm.uiState.value.hasInput)
    }

    @Test
    fun `a picked picture keeps its framing and a new pick replaces both`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setPicture("content://picked/1", framing)
        vm.setPicture("content://picked/2", PhotoCrop.Full)
        assertEquals("content://picked/2", vm.uiState.value.pictureUri)
        assertEquals(PhotoCrop.Full, vm.uiState.value.pictureCrop)
    }

    // Edit mode

    @Test
    fun `create mode has no character ID and is loaded at once`() = runTest(dispatcher) {
        val vm = viewModel()

        assertFalse(vm.uiState.value.isEditing)
        assertEquals(CardLoad.Loaded, vm.uiState.value.load)
        assertTrue(repository.loadedCards.isEmpty())
    }

    @Test
    fun `edit mode loads the card before showing the fields`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        repository.loadGate = gate
        val vm = editViewModel()

        assertEquals(CardLoad.Loading, vm.uiState.value.load)
        assertFalse(vm.uiState.value.canSave)
        assertEquals(listOf("Ash.png"), repository.loadedCards)

        gate.complete(Unit)
        runCurrent()
        val state = vm.uiState.value
        assertEquals(CardLoad.Loaded, state.load)
        assertEquals(CharacterCard("Ash", "A ranger.", "Hello there."), state.form)
        assertTrue(state.changes.isEmpty)
        assertFalse(state.canSave)
    }

    @Test
    fun `after a failed load, the page being ready again reads the card, and never what was typed`() = runTest(dispatcher) {
        repository.card = null
        val vm = editViewModel()
        repository.card = fullCard
        page.pageReady.emit(Unit)
        runCurrent()
        assertEquals(CardLoad.Loaded, vm.uiState.value.load)
        vm.update(vm.uiState.value.form.copy(description = "Typed"))
        page.pageReady.emit(Unit)
        runCurrent()
        assertEquals("Typed", vm.uiState.value.form.description)
    }

    @Test
    fun `a failed load shows the error and Retry reads the card again`() = runTest(dispatcher) {
        repository.card = null
        val vm = editViewModel()
        assertEquals(CardLoad.Failed, vm.uiState.value.load)

        repository.card = CharacterCard("Ash", "A ranger.", "Hello there.")
        vm.retryLoad()
        runCurrent()

        assertEquals(CardLoad.Loaded, vm.uiState.value.load)
        assertEquals(listOf("Ash.png", "Ash.png"), repository.loadedCards)
    }

    @Test
    fun `edit mode shows the card's current picture from the list`() = runTest(dispatcher) {
        repository.characters.value = listOf(character("Ash"), character("Bob"))
        val vm = editViewModel()

        assertEquals(character("Ash").portraitUrl, vm.uiState.value.currentPictureUrl)
    }

    @Test
    fun `a rename sends only the name, without its outer spaces`() = runTest(dispatcher) {
        val vm = editViewModel()

        vm.type(name = " Ash Reed ", description = "A ranger.", firstMessage = "Hello there.")
        assertNull(vm.uiState.value.savedAs)
        vm.save()
        runCurrent()

        assertEquals(listOf("Ash.png" to CharacterChanges(mapOf(CharacterField.Name to "Ash Reed"))), repository.updates)
    }

    @Test
    fun `an emptied name can't be saved and says so`() = runTest(dispatcher) {
        val vm = editViewModel()
        assertFalse(vm.uiState.value.isNameMissing)

        vm.type(name = "  ", description = "Changed.", firstMessage = "Hello there.")
        assertTrue(vm.uiState.value.isNameMissing)
        assertFalse(vm.uiState.value.canSave)
        vm.save()
        runCurrent()
        assertTrue(repository.updates.isEmpty())
    }

    @Test
    fun `changing or clearing a single field saves only that field`() = runTest(dispatcher) {
        repository.card = fullCard
        val vm = editViewModel()

        val edits = mapOf<CharacterCard, Pair<CharacterField, String>>(
            fullCard.copy(scenario = "") to (CharacterField.Scenario to ""),
            fullCard.copy(personality = "dry, kind") to (CharacterField.Personality to "dry, kind"),
            fullCard.copy(reminder = "") to (CharacterField.Reminder to ""),
            fullCard.copy(reminderDepth = "0") to (CharacterField.ReminderDepth to "0"),
            fullCard.copy(reminderDepth = "9999") to (CharacterField.ReminderDepth to "9999"),
            fullCard.copy(reminderDepth = "") to (CharacterField.ReminderDepth to "4"),
            fullCard.copy(reminderFrom = ReminderFrom.You) to (CharacterField.ReminderRole to "user"),
            fullCard.copy(startInstructions = "") to (CharacterField.StartInstructions to ""),
            fullCard.copy(endInstructions = "Keep it short.") to (CharacterField.EndInstructions to "Keep it short."),
            fullCard.copy(notes = "") to (CharacterField.Notes to ""),
            fullCard.copy(tags = "ranger, cozy") to (CharacterField.Tags to "ranger, cozy"),
            fullCard.copy(tags = "") to (CharacterField.Tags to ""),
            fullCard.copy(madeBy = "") to (CharacterField.MadeBy to ""),
            fullCard.copy(version = "2") to (CharacterField.Version to "2"),
            fullCard.copy(exampleChats = emptyList()) to (CharacterField.Examples to "")
        )
        edits.forEach { (form, change) ->
            vm.update(form)
            assertEquals(CharacterChanges(mapOf(change)), vm.uiState.value.changes)
            assertTrue(vm.uiState.value.canSave)
        }
        vm.update(fullCard)
        assertFalse(vm.uiState.value.canSave)
    }

    @Test
    fun `an emptied number box over a card with the default is no change`() = runTest(dispatcher) {
        val vm = editViewModel()

        vm.update(repository.card!!.copy(reminderDepth = ""))

        assertTrue(vm.uiState.value.changes.isEmpty)
    }

    // Token counts

    @Test
    fun `the total holds what is sent every time, not the first message or the instructions`() = runTest(dispatcher) {
        repository.card = fullCard
        tokenCounter.answer = { it.length }
        val vm = editViewModel()
        assertNull(vm.uiState.value.alwaysSentTokens)
        advanceUntilIdle()

        val expected = with(fullCard) { listOf(name, description, scenario, personality, reminder).sumOf { it.length } }
        assertEquals(expected, vm.uiState.value.alwaysSentTokens)
        assertEquals(fullCard.firstMessage.length, vm.uiState.value.tokensIn(CharacterField.FirstMessage))
        assertEquals(fullCard.endInstructions.length, vm.uiState.value.tokensIn(CharacterField.EndInstructions))
    }

    @Test
    fun `an empty form counts nothing and totals zero`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        assertTrue(tokenCounter.countedTexts.isEmpty())
        assertEquals(0, vm.uiState.value.alwaysSentTokens)
    }

    @Test
    fun `when one field can't be counted the total is hidden, and Save still works`() = runTest(dispatcher) {
        tokenCounter.answer = { text -> if (text == "A ranger.") null else 3 }
        val vm = viewModel()
        vm.type(name = "Ash", description = "A ranger.")
        advanceUntilIdle()

        assertEquals(3, vm.uiState.value.tokensIn(CharacterField.Name))
        assertNull(vm.uiState.value.tokensIn(CharacterField.Description))
        assertNull(vm.uiState.value.alwaysSentTokens)
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun `a count that failed is asked for again`() = runTest(dispatcher) {
        var ready = false
        tokenCounter.answer = { if (ready) 3 else null }
        val vm = viewModel()
        vm.type(name = "Ash")
        advanceTimeBy(1.seconds)
        assertNull(vm.uiState.value.alwaysSentTokens)

        ready = true
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.alwaysSentTokens)
    }

    @Test
    fun `only the field that was typed in is counted again, once typing pauses`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.type(name = "Ash", description = "A ranger.")
        advanceUntilIdle()
        tokenCounter.countedTexts.clear()

        vm.type(name = "Ash", description = "A ranger. T")
        runCurrent()
        vm.type(name = "Ash", description = "A ranger. Tall.")
        advanceUntilIdle()

        assertEquals(listOf("A ranger. Tall."), tokenCounter.countedTexts)
    }

    @Test
    fun `a late count of older text is never shown for the new text`() = runTest(dispatcher) {
        val slow = CompletableDeferred<Int?>()
        tokenCounter.answer = { text -> if (text == "Old") slow.await() else 7 }
        val vm = viewModel()
        vm.type(name = "Ash", description = "Old")
        advanceUntilIdle()

        vm.type(name = "Ash", description = "New")
        slow.complete(99)
        runCurrent()
        assertNull(vm.uiState.value.tokensIn(CharacterField.Description))

        advanceUntilIdle()
        assertEquals(7, vm.uiState.value.tokensIn(CharacterField.Description))
    }

    @Test
    fun `only fields that differ exactly as typed are changes`() = runTest(dispatcher) {
        val vm = editViewModel()

        vm.type(name = "Ash", description = "A ranger. ", firstMessage = "Hello there.")
        assertEquals(CharacterChanges(mapOf(CharacterField.Description to "A ranger. ")), vm.uiState.value.changes)
        assertTrue(vm.uiState.value.canSave)

        vm.type(name = "Ash", description = "A ranger.", firstMessage = "")
        assertEquals(CharacterChanges(mapOf(CharacterField.FirstMessage to "")), vm.uiState.value.changes)

        vm.type(name = "Ash", description = "A ranger.", firstMessage = "Hello there.")
        assertTrue(vm.uiState.value.changes.isEmpty)
        assertFalse(vm.uiState.value.canSave)
    }

    @Test
    fun `a new picture with its framing is a change`() = runTest(dispatcher) {
        val vm = editViewModel()

        vm.setPicture("content://picked/1", framing)
        assertEquals(CharacterChanges(pictureUri = "content://picked/1", pictureCrop = framing), vm.uiState.value.changes)
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun `save waits while a reply generates in edit mode`() = runTest(dispatcher) {
        val vm = editViewModel()
        vm.type(name = "Ash", description = "Changed.", firstMessage = "Hello there.")

        repository.generatingChat.value = ChatRef("Bob.png", "Bob - 1")
        runCurrent()
        assertFalse(vm.uiState.value.canSave)
        vm.save()
        runCurrent()
        assertTrue(repository.updates.isEmpty())

        repository.generatingChat.value = null
        runCurrent()
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun `save sends only the changes and closes on success`() = runTest(dispatcher) {
        val vm = editViewModel()
        val events = events(vm)
        vm.type(name = "Ash", description = "A ranger.", firstMessage = "Well met.")

        vm.save()
        runCurrent()

        assertEquals(listOf("Ash.png" to CharacterChanges(mapOf(CharacterField.FirstMessage to "Well met."))), repository.updates)
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
    }

    @Test
    fun `a failed save keeps the inputs and shows the error`() = runTest(dispatcher) {
        repository.updateSucceeds = false
        val vm = editViewModel()
        val events = events(vm)
        vm.type(name = "Ash", description = "Changed.", firstMessage = "Hello there.")

        vm.save()
        runCurrent()

        val state = vm.uiState.value
        assertEquals(CreateCharacterError.Failed, state.error)
        assertFalse(state.isSaving)
        assertEquals("Changed.", state.form.description)
        assertTrue(state.canSave)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `after a failed save, a field typed back to its old text is sent again`() = runTest(dispatcher) {
        repository.updateSucceeds = false
        val vm = editViewModel()
        vm.type(name = "Ash Reed", description = "A ranger.", firstMessage = "Hello there.")
        vm.save()
        runCurrent()

        vm.type(name = "Ash", description = "A ranger.", firstMessage = "Hello there.")
        assertTrue(vm.uiState.value.canSave)
        repository.updateSucceeds = true
        vm.save()
        runCurrent()

        assertEquals("Ash.png" to CharacterChanges(mapOf(CharacterField.Name to "Ash")), repository.updates.last())
    }

    @Test
    fun `Back asks first only when something changed`() = runTest(dispatcher) {
        val vm = editViewModel()
        val events = events(vm)

        vm.back()
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
        assertFalse(vm.uiState.value.showDiscard)

        vm.type(name = "Ash", description = "Changed.", firstMessage = "Hello there.")
        vm.back()
        assertTrue(vm.uiState.value.showDiscard)
        assertEquals(1, events.size)
    }

    @Test
    fun `Back while loading or saving just leaves`() = runTest(dispatcher) {
        repository.loadGate = CompletableDeferred()
        val loading = editViewModel()
        val loadingEvents = events(loading)
        loading.back()
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), loadingEvents)

        repository.loadGate = null
        repository.updateGate = CompletableDeferred()
        val saving = editViewModel()
        val savingEvents = events(saving)
        saving.type(name = "Ash", description = "Changed.", firstMessage = "Hello there.")
        saving.save()
        runCurrent()
        assertTrue(saving.uiState.value.isSaving)
        saving.back()
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), savingEvents)
        assertFalse(saving.uiState.value.showDiscard)
    }

    // Other greetings and example chats

    private val withGreetings = CharacterCard(name = "Dr: Ash", description = "A ranger.", otherGreetings = listOf("Two.", " ", "Three."))

    @Test
    fun `a new character's greetings go in a second write, then its chat opens`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        vm.update(withGreetings)

        vm.save()
        runCurrent()

        assertEquals(1, repository.createdCharacters.size)
        assertEquals(listOf("New.png" to listOf("Two.", "Three.")), repository.savedGreetings)
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.OpenChat("New.png")), events)
    }

    @Test
    fun `without greetings there is no second write`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.update(CharacterCard(name = "Ash", otherGreetings = listOf("")))
        vm.save()
        runCurrent()

        assertEquals(1, repository.createdCharacters.size)
        assertTrue(repository.savedGreetings.isEmpty())
    }

    @Test
    fun `created but greetings failed becomes Edit, and Save again never creates a second copy`() = runTest(dispatcher) {
        repository.greetingsSucceed = false
        repository.characters.value = listOf(character("New"))
        val vm = viewModel()
        val events = events(vm)
        vm.update(withGreetings)
        vm.setPicture("content://picked/1", framing)
        vm.save()
        runCurrent()

        val state = vm.uiState.value
        assertEquals(CreateCharacterError.GreetingsNotSaved, state.error)
        assertEquals("New.png", state.editingId)
        assertEquals(withGreetings.copy(name = "Dr Ash"), state.form)
        assertTrue(state.changes.isEmpty)
        assertNull(state.pictureUri)
        assertEquals(character("New").portraitUrl, state.currentPictureUrl)
        assertTrue(state.canSave)
        assertTrue(events.isEmpty())
        assertNull(unsaved.kept)

        repository.greetingsSucceed = true
        vm.save()
        runCurrent()
        assertEquals(1, repository.createdCharacters.size)
        assertTrue(repository.updates.isEmpty())
        assertEquals("New.png" to listOf("Two.", "Three."), repository.savedGreetings.last())
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.OpenChat("New.png")), events)
    }

    @Test
    fun `created without its picture becomes Edit with the picture still picked, and Save sends only that`() = runTest(dispatcher) {
        repository.createSavesPicture = false
        val vm = viewModel()
        val events = events(vm)
        vm.update(withGreetings)
        vm.setPicture("content://picked/1", framing)
        vm.save()
        runCurrent()

        val state = vm.uiState.value
        assertEquals(CreateCharacterError.PictureNotSaved, state.error)
        assertEquals("New.png", state.editingId)
        assertEquals("content://picked/1" to framing, state.pictureUri to state.pictureCrop)
        assertEquals("New.png" to listOf("Two.", "Three."), repository.savedGreetings.single())
        assertTrue(events.isEmpty())

        vm.save()
        runCurrent()
        assertEquals(1, repository.createdCharacters.size)
        val pictureOnly = CharacterChanges(pictureUri = "content://picked/1", pictureCrop = framing)
        assertEquals(listOf("New.png" to pictureOnly), repository.updates)
        assertEquals(1, repository.savedGreetings.size)
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.OpenChat("New.png")), events)
    }

    @Test
    fun `when neither the picture nor the greetings were saved, Save sends both again`() = runTest(dispatcher) {
        repository.createSavesPicture = false
        repository.greetingsSucceed = false
        val vm = viewModel()
        val events = events(vm)
        vm.update(withGreetings)
        vm.setPicture("content://picked/1", framing)
        vm.save()
        runCurrent()
        assertEquals(CreateCharacterError.PictureAndGreetingsNotSaved, vm.uiState.value.error)

        repository.greetingsSucceed = true
        vm.save()
        runCurrent()
        assertEquals(1, repository.updates.size)
        assertEquals(2, repository.savedGreetings.size)
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.OpenChat("New.png")), events)
    }

    @Test
    fun `after the greetings failed, Save also sends fields changed since, and an emptied list of greetings`() = runTest(dispatcher) {
        repository.greetingsSucceed = false
        val vm = viewModel()
        vm.update(withGreetings)
        vm.save()
        runCurrent()
        repository.greetingsSucceed = true

        vm.update(vm.uiState.value.form.copy(scenario = "A camp.", otherGreetings = emptyList()))
        vm.save()
        runCurrent()

        assertEquals(listOf("New.png" to CharacterChanges(mapOf(CharacterField.Scenario to "A camp."))), repository.updates)
        assertEquals("New.png" to emptyList<String>(), repository.savedGreetings.last())
    }

    @Test
    fun `in Edit only changed greetings are saved, and nothing else`() = runTest(dispatcher) {
        repository.card = fullCard
        val vm = editViewModel()
        val events = events(vm)
        assertFalse(vm.uiState.value.canSave)

        vm.update(fullCard.copy(otherGreetings = listOf("Two.", "Three.")))
        assertTrue(vm.uiState.value.canSave)
        vm.save()
        runCurrent()

        assertTrue(repository.updates.isEmpty())
        assertEquals(listOf("Ash.png" to listOf("Two.", "Three.")), repository.savedGreetings)
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
    }

    @Test
    fun `after only the greetings failed in Edit, Save sends just the greetings again`() = runTest(dispatcher) {
        repository.card = fullCard
        repository.greetingsSucceed = false
        val vm = editViewModel()
        val events = events(vm)
        vm.update(fullCard.copy(scenario = "", otherGreetings = emptyList()))
        vm.save()
        runCurrent()
        assertEquals(CreateCharacterError.GreetingsNotSaved, vm.uiState.value.error)
        assertEquals(1, repository.updates.size)

        repository.greetingsSucceed = true
        vm.update(vm.uiState.value.form.copy(otherGreetings = fullCard.otherGreetings))
        vm.save()
        runCurrent()
        assertEquals(1, repository.updates.size)
        assertEquals("Ash.png" to fullCard.otherGreetings, repository.savedGreetings.last())
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
    }

    @Test
    fun `in Edit the greetings aren't sent when saving the fields failed`() = runTest(dispatcher) {
        repository.card = fullCard
        repository.updateSucceeds = false
        val vm = editViewModel()
        vm.update(fullCard.copy(scenario = "", otherGreetings = emptyList()))
        vm.save()
        runCurrent()

        assertEquals(CreateCharacterError.Failed, vm.uiState.value.error)
        assertTrue(repository.savedGreetings.isEmpty())
    }

    @Test
    fun `leaving during the first write still sends the second`() = runTest(dispatcher) {
        repository.createGate = CompletableDeferred()
        val vm = viewModel()
        vm.update(withGreetings)
        vm.save()
        runCurrent()
        vm.back()
        vm.viewModelScope.cancel()

        repository.createGate!!.complete(Unit)
        runCurrent()
        assertEquals(1, repository.savedGreetings.size)
        assertNull(unsaved.kept)
    }

    /** Saves [vm] and leaves at once; answers how often the user was told of a failed save once [gate] lets it end. */
    private fun TestScope.toldAfterLeaving(vm: CreateCharacterViewModel, gate: CompletableDeferred<Unit>): Int {
        var told = 0
        backgroundScope.launch { lastingSaves.failedLater.collect { told++ } }
        vm.save()
        runCurrent()
        vm.back()
        vm.viewModelScope.cancel()
        gate.complete(Unit)
        runCurrent()
        return told
    }

    @Test
    fun `an edit that failed after leaving is told, also when only the greetings failed`() = runTest(dispatcher) {
        repository.card = fullCard
        val edited = fullCard.copy(description = "New.", otherGreetings = listOf("New."))
        fun left(): Int {
            val gate = CompletableDeferred<Unit>()
            repository.updateGate = gate
            return toldAfterLeaving(editViewModel().apply { update(edited) }, gate)
        }
        assertEquals(0, left())
        repository.greetingsSucceed = false
        assertEquals(1, left())
        repository.updateSucceeds = false
        assertEquals(1, left())
    }

    @Test
    fun `a new character without its picture is told after leaving`() = runTest(dispatcher) {
        repository.createGate = CompletableDeferred()
        repository.createSavesPicture = false
        assertEquals(1, toldAfterLeaving(viewModel().apply { update(withGreetings) }, repository.createGate!!))
    }

    @Test
    fun `New character opened during a save asks nothing and keeps its own text`() = runTest(dispatcher) {
        repository.createGate = CompletableDeferred()
        val first = viewModel()
        first.update(withGreetings)
        first.save()
        runCurrent()
        first.back()

        val second = viewModel()
        assertNull(second.uiState.value.kept)
        second.keepUnsaved()
        assertEquals(withGreetings, unsaved.kept?.card)
        second.type(name = "Bea")
        advanceTimeBy(1100.milliseconds)
        first.keepUnsaved()

        repository.createGate!!.complete(Unit)
        runCurrent()
        assertEquals("Bea", unsaved.kept?.card?.name)
        assertEquals(1, repository.createdCharacters.size)
    }

    @Test
    fun `a save that failed after leaving is offered by the next New character`() = runTest(dispatcher) {
        repository.createGate = CompletableDeferred()
        repository.createdAvatar = null
        val first = viewModel()
        first.update(withGreetings)
        first.save()
        runCurrent()
        first.back()

        repository.createGate!!.complete(Unit)
        runCurrent()
        assertEquals(withGreetings, viewModel().uiState.value.kept?.card)
    }

    @Test
    fun `a second new character that is empty or discarded doesn't delete the one whose save failed`() = runTest(dispatcher) {
        repository.createdAvatar = null
        val uses = listOf<(CreateCharacterViewModel) -> Unit>(
            { it.keepUnsaved() },
            { it.type(name = "B"); runCurrent(); it.type(); advanceTimeBy(1100.milliseconds) },
            { it.type(name = "B"); it.back(); it.discard(); it.keepUnsaved() }
        )
        uses.forEach { use ->
            unsaved.kept = null
            repository.createGate = CompletableDeferred()
            val first = viewModel()
            first.update(withGreetings)
            first.save()
            runCurrent()
            first.back()
            val second = viewModel()
            repository.createGate!!.complete(Unit)
            runCurrent()

            use(second)
            runCurrent()
            assertEquals(withGreetings, viewModel().uiState.value.kept?.card)
        }
    }

    @Test
    fun `Back from a list returns to the form with the changes kept`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        vm.openList(CharacterTextList.Greetings)
        vm.update(withGreetings)
        vm.back()

        assertNull(vm.uiState.value.openList)
        assertEquals(withGreetings, vm.uiState.value.form)
        assertFalse(vm.uiState.value.showDiscard)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `an open list's texts are counted, each once`() = runTest(dispatcher) {
        tokenCounter.answer = { it.length }
        val vm = viewModel()
        vm.update(CharacterCard(otherGreetings = listOf("Two.", "", "Two.", "Three.")))
        advanceUntilIdle()
        assertTrue(tokenCounter.countedTexts.isEmpty())

        vm.openList(CharacterTextList.Greetings)
        advanceUntilIdle()
        assertEquals(listOf("Two.", "Three."), tokenCounter.countedTexts)
        assertEquals(6, vm.uiState.value.tokensIn("Three."))
        assertNull(vm.uiState.value.tokensIn("Another."))
    }

    // The unsaved character kept on the phone

    @Test
    fun `an unsaved character is stored a second after the last change, with its picture`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.type(name = "As")
        advanceTimeBy(900.milliseconds)
        vm.type(name = "Ash")
        advanceTimeBy(900.milliseconds)
        assertEquals(0, unsaved.writes)
        advanceTimeBy(200.milliseconds)
        assertEquals(1, unsaved.writes)

        vm.setPicture("content://picked/1", framing)
        advanceTimeBy(1100.milliseconds)
        assertEquals(NewCharacter(CharacterCard(name = "Ash"), "content://picked/1", framing), unsaved.kept)
    }

    @Test
    fun `going to the background stores an unsaved character at once`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.type(name = "Ash")
        vm.keepUnsaved()
        assertEquals("Ash", unsaved.kept?.card?.name)
    }

    @Test
    fun `Continue restores the unsaved character's text, picture and crop`() = runTest(dispatcher) {
        val kept = NewCharacter(withGreetings, "file:///picture", framing)
        unsaved.kept = kept
        val vm = viewModel()
        assertEquals(kept, vm.uiState.value.kept)

        vm.continueKept()
        assertNull(vm.uiState.value.kept)
        assertEquals(kept, vm.uiState.value.newCharacter)
        vm.type(name = "Bea")
        advanceUntilIdle()
        assertEquals("Bea", unsaved.kept?.card?.name)
    }

    @Test
    fun `Continue keeps a picture that was picked while the app was closed, Start over drops it`() = runTest(dispatcher) {
        unsaved.kept = NewCharacter(withGreetings, "file:///old", PhotoCrop.Full)
        val vm = viewModel()
        vm.setPicture("content://picked/1", framing)
        vm.continueKept()
        assertEquals(NewCharacter(withGreetings, "content://picked/1", framing), vm.uiState.value.newCharacter)

        unsaved.kept = NewCharacter(withGreetings)
        val other = viewModel()
        other.setPicture("content://picked/1", framing)
        other.startOver()
        assertTrue(other.uiState.value.newCharacter.isBlank)
    }

    @Test
    fun `Start over deletes the stored character, and the next one is stored again`() = runTest(dispatcher) {
        unsaved.kept = NewCharacter(withGreetings)
        val vm = viewModel()
        vm.startOver()
        assertNull(unsaved.kept)
        assertTrue(vm.uiState.value.newCharacter.isBlank)

        vm.type(name = "Bea")
        advanceUntilIdle()
        assertEquals("Bea", unsaved.kept?.card?.name)
    }

    @Test
    fun `closing the Continue or Start over question keeps the stored character`() = runTest(dispatcher) {
        unsaved.kept = NewCharacter(withGreetings)
        val vm = viewModel()
        val events = events(vm)
        vm.keepUnsaved()
        vm.leaveKept()
        advanceUntilIdle()

        assertEquals(withGreetings, unsaved.kept?.card)
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
    }

    @Test
    fun `a stored character is deleted once it is created, and not stored again`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.type(name = "Ash")
        vm.keepUnsaved()
        vm.save()
        advanceUntilIdle()
        vm.keepUnsaved()

        assertNull(unsaved.kept)
    }

    @Test
    fun `Discard deletes the stored character, but a failed create keeps it`() = runTest(dispatcher) {
        repository.createdAvatar = null
        val vm = viewModel()
        vm.type(name = "Ash")
        CreateCharacterFailure.entries.forEach { failure ->
            repository.createFailure = failure
            vm.save()
            advanceUntilIdle()
            assertEquals("Ash", unsaved.kept?.card?.name)
        }
        vm.discard()
        vm.keepUnsaved()
        assertNull(unsaved.kept)
    }

    @Test
    fun `editing an existing character never changes the stored unsaved one`() = runTest(dispatcher) {
        val kept = NewCharacter(withGreetings)
        unsaved.kept = kept
        val vm = editViewModel()
        assertNull(vm.uiState.value.kept)
        vm.type(name = "Ash", description = "Changed.")
        advanceUntilIdle()
        vm.keepUnsaved()
        vm.discard()

        assertEquals(kept, unsaved.kept)
        assertEquals(0, unsaved.writes)
    }
}
