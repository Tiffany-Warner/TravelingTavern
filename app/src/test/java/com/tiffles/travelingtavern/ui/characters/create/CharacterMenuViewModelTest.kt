package com.tiffles.travelingtavern.ui.characters.create

import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakePictureRepository
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterException
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterFailure
import com.tiffles.travelingtavern.ui.characters.list.CharactersEvent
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CharacterMenuViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val characters = FakeCharacterRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the menu offers Picture settings only once there is a picture profile`() = runTest(dispatcher) {
        val pictures = FakePictureRepository(PictureSettings())
        val vm = CharacterMenuViewModel(pictures, characters)
        backgroundScope.launch(dispatcher) { vm.items.collect {} }
        assertEquals(CharacterMenuItems(), vm.items.value)
        val profile = PictureProfile("a", "A", PictureService.Google, PictureModel("g", "G", takesPortrait = true))
        pictures.settings.value = PictureSettings(profiles = listOf(profile), defaultId = "a")
        assertEquals(CharacterMenuItems(hasPictures = true), vm.items.value)
    }

    private fun TestScope.menu(events: MutableList<CharacterMenuEvent> = mutableListOf()): CharacterMenuViewModel {
        val vm = CharacterMenuViewModel(FakePictureRepository(PictureSettings()), characters)
        backgroundScope.launch(dispatcher) { vm.items.collect {} }
        backgroundScope.launch(dispatcher) { vm.events.collect { events += it } }
        return vm
    }

    @Test
    fun `Delete asks first, and Cancel deletes nothing`() = runTest(dispatcher) {
        val vm = menu()
        vm.onDelete("Ash.png", "Ash")
        assertEquals(CharacterToDelete("Ash.png", "Ash"), vm.toDelete.value)
        vm.onDismissDelete()
        assertNull(vm.toDelete.value)
        vm.onConfirmDelete()
        assertTrue(characters.deletedCharacters.isEmpty())
    }

    @Test
    fun `a confirmed delete holds the dialog, deletes once and then closes the page`() = runTest(dispatcher) {
        val events = mutableListOf<CharacterMenuEvent>()
        val gate = CompletableDeferred<Unit>()
        characters.deleteCharacterGate = gate
        val vm = menu(events)
        vm.onDelete("Ash.png", "Ash")
        vm.onConfirmDelete()
        vm.onConfirmDelete()
        vm.onDismissDelete()
        assertEquals(CharacterToDelete("Ash.png", "Ash", isDeleting = true), vm.toDelete.value)
        assertEquals(listOf("Ash.png"), characters.deletedCharacters)
        assertTrue(events.isEmpty())
        gate.complete(Unit)
        assertEquals(listOf<CharacterMenuEvent>(CharacterMenuEvent.Deleted), events)
        assertNull(vm.toDelete.value)
    }

    @Test
    fun `a failed delete keeps the page open and says why, but a lease refusal says nothing`() = runTest(dispatcher) {
        val events = mutableListOf<CharacterMenuEvent>()
        val vm = menu(events)
        listOf(DeleteCharacterFailure.Failed, DeleteCharacterFailure.Refused).forEach {
            characters.deleteFailure = DeleteCharacterException(it, "no")
            vm.onDelete("Ash.png", "Ash")
            vm.onConfirmDelete()
        }
        assertEquals(listOf<CharacterMenuEvent>(CharacterMenuEvent.DeleteFailed(CharactersEvent.DeleteFailed("Ash", busy = false))), events)
        assertNull(vm.toDelete.value)
    }

    @Test
    fun `nothing is deleted while a reply generates`() = runTest(dispatcher) {
        val vm = menu()
        vm.onDelete("Ash.png", "Ash")
        characters.generatingChat.value = ChatRef("Bob.png", "Bob - 1")
        vm.onConfirmDelete()
        vm.onDismissDelete()
        vm.onDelete("Ash.png", "Ash")
        assertNull(vm.toDelete.value)
        assertTrue(characters.deletedCharacters.isEmpty())
    }
}
