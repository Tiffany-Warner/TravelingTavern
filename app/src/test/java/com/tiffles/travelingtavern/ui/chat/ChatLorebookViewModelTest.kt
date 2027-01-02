package com.tiffles.travelingtavern.ui.chat

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.ChatLorebook
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatLorebookViewModelTest {

    private val lorebooks = FakeLorebookRepository()
    private val characters = FakeCharacterRepository()
    private val mara = character("Mara")
    private val chatFile = "Mara - 2026-12-10"

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        characters.characters.value = listOf(mara)
        lorebooks.lorebooks.value = listOf(
            lorebook("Harbor City", characterIds = listOf(mara.id)),
            lorebook("Old Docks"),
            lorebook("World Rules", global = true)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel() = ChatLorebookViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to mara.id)),
        GetLorebooksUseCase(lorebooks, characters),
        characters,
        lorebooks
    ).also { vm -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} } }

    private fun TestScope.openedWith(current: String?, memoryBooks: Boolean = false) = viewModel().also {
        lorebooks.chatBook = ChatLorebook(current, memoryBooks)
        it.open(chatFile)
    }

    @Test
    fun `opening reads the chat's lorebook and lists the others with their notes`() = runTest {
        val vm = openedWith("Old Docks", memoryBooks = true)
        val state = vm.uiState.value

        assertTrue(state.isOpen)
        assertEquals("Old Docks", state.current?.lorebook?.name)
        assertTrue(state.memoryBooks)
        assertEquals("Mara", state.characterName)
        assertEquals(
            listOf("Harbor City" to ChatLorebookNote.Character, "World Rules" to ChatLorebookNote.Global),
            state.options.map { it.card.lorebook.name to it.note }
        )
    }

    @Test
    fun `picking a book when the chat has none sets it at once`() = runTest {
        val vm = openedWith(null)

        vm.pick("Old Docks")

        assertEquals(listOf(Triple(mara.id, chatFile, "Old Docks")), lorebooks.chatLorebookChanges)
        assertEquals("Old Docks", vm.uiState.value.current?.lorebook?.name)
        assertNull(vm.uiState.value.confirm)
    }

    @Test
    fun `a character's own book can be picked`() = runTest {
        val vm = openedWith(null)

        vm.pick("Harbor City")

        assertEquals("Harbor City", lorebooks.chatLorebookChanges.single().third)
    }

    @Test
    fun `replacing asks first, with the Memory Books flag, and Cancel sends nothing`() = runTest {
        val vm = openedWith("Old Docks", memoryBooks = true)

        vm.pick("World Rules")

        assertEquals(ChatLorebookConfirm.Replace("Old Docks", "World Rules", memoryBooks = true), vm.uiState.value.confirm)
        vm.cancelConfirm()
        assertNull(vm.uiState.value.confirm)
        assertTrue(lorebooks.chatLorebookChanges.isEmpty())
        assertEquals("Old Docks", vm.uiState.value.current?.lorebook?.name)
    }

    @Test
    fun `replacing without Memory Books has no Memory Books line, and confirming writes the new book`() = runTest {
        val vm = openedWith("Old Docks")

        vm.pick("World Rules")
        assertFalse((vm.uiState.value.confirm as ChatLorebookConfirm.Replace).memoryBooks)
        vm.confirm()

        assertEquals("World Rules", lorebooks.chatLorebookChanges.single().third)
        assertEquals("World Rules", vm.uiState.value.current?.lorebook?.name)
    }

    @Test
    fun `removing asks first, then removes`() = runTest {
        val vm = openedWith("Old Docks")

        vm.requestRemove()
        assertEquals(ChatLorebookConfirm.Remove("Old Docks"), vm.uiState.value.confirm)
        assertTrue(lorebooks.chatLorebookChanges.isEmpty())
        vm.confirm()

        assertEquals(Triple(mara.id, chatFile, null), lorebooks.chatLorebookChanges.single())
        assertNull(vm.uiState.value.current)
    }

    @Test
    fun `a failed write keeps the old book and says so`() = runTest {
        val vm = openedWith("Old Docks")
        lorebooks.failure = LorebookFailure.Failed

        vm.pick("World Rules")
        vm.confirm()

        assertEquals("Old Docks", vm.uiState.value.current?.lorebook?.name)
        assertEquals(ChatLorebookError.Failed, vm.uiState.value.error)
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun `a busy answer keeps the old state and says to wait for the reply`() = runTest {
        val vm = openedWith(null)
        lorebooks.failure = LorebookFailure.Busy

        vm.pick("Old Docks")

        assertNull(vm.uiState.value.current)
        assertEquals(ChatLorebookError.Busy, vm.uiState.value.error)

        lorebooks.failure = LorebookFailure.ChatLoading
        vm.pick("Old Docks")
        assertEquals(ChatLorebookError.ChatLoading, vm.uiState.value.error)
    }

    @Test
    fun `a chat the page no longer has open is NotOpen, for a read and a write`() = runTest {
        lorebooks.chatLorebookFailure = LorebookFailure.NotFound
        val vm = openedWith(null)
        assertEquals(ChatLorebookError.NotOpen, vm.uiState.value.error)

        lorebooks.chatLorebookFailure = null
        vm.open(chatFile)
        lorebooks.failure = LorebookFailure.NotFound
        vm.pick("Old Docks")
        assertEquals(ChatLorebookError.NotOpen, vm.uiState.value.error)
    }

    @Test
    fun `a chat whose file isn't known yet can't be changed`() = runTest {
        val vm = viewModel()

        vm.open(null)
        vm.pick("Old Docks")

        assertEquals(ChatLorebookError.LoadFailed, vm.uiState.value.error)
        assertEquals(0, lorebooks.chatLorebookReads)
        assertTrue(lorebooks.chatLorebookChanges.isEmpty())
    }

    @Test
    fun `an error shows when the chat's lorebook can't be read`() = runTest {
        lorebooks.chatLorebookFailure = LorebookFailure.Failed
        val vm = openedWith(null)

        assertEquals(ChatLorebookError.LoadFailed, vm.uiState.value.error)
        vm.pick("Old Docks")
        assertTrue(lorebooks.chatLorebookChanges.isEmpty())
    }

    @Test
    fun `opening again reads again, so a chat switch shows that chat's book`() = runTest {
        val vm = openedWith("Old Docks")
        vm.dismiss()
        assertFalse(vm.uiState.value.isOpen)

        lorebooks.chatBook = ChatLorebook("World Rules", memoryBooksSavesHere = false)
        vm.open("Mara - other chat")

        assertEquals(2, lorebooks.chatLorebookReads)
        assertEquals("World Rules", vm.uiState.value.current?.lorebook?.name)
    }

    @Test
    fun `while saving, the picked row says so, and the current one for a remove`() = runTest {
        val vm = openedWith("Old Docks")
        lorebooks.actionGate = CompletableDeferred()

        vm.pick("World Rules")
        vm.confirm()
        assertEquals("World Rules", vm.uiState.value.savingName)
        lorebooks.actionGate?.complete(Unit)
        assertNull(vm.uiState.value.savingName)

        lorebooks.actionGate = CompletableDeferred()
        vm.requestRemove()
        vm.confirm()
        assertEquals("World Rules", vm.uiState.value.savingName)
        lorebooks.actionGate?.complete(Unit)
        assertNull(vm.uiState.value.current)
    }

    @Test
    fun `closing while saving neither cancels nor undoes the save`() = runTest {
        val vm = openedWith(null)
        lorebooks.actionGate = CompletableDeferred()
        vm.pick("Old Docks")

        var settled = 0
        vm.dismiss { settled++ }
        assertFalse(vm.uiState.value.isOpen)
        assertEquals("told only once the save has ended", 0, settled)
        lorebooks.actionGate?.complete(Unit)
        assertEquals(1, settled)

        assertEquals(listOf(Triple(mara.id, chatFile, "Old Docks")), lorebooks.chatLorebookChanges)
        assertFalse("a closed sheet stays closed", vm.uiState.value.isOpen)
        assertNull(vm.uiState.value.savingName)
    }

    @Test
    fun `opening again during a save reads once the save has ended`() = runTest {
        val vm = openedWith(null)
        lorebooks.actionGate = CompletableDeferred()
        vm.pick("Old Docks")
        vm.dismiss()

        vm.open(chatFile)
        assertTrue(vm.uiState.value.isLoading)
        assertEquals(1, lorebooks.chatLorebookReads)
        lorebooks.actionGate?.complete(Unit)

        assertEquals(2, lorebooks.chatLorebookReads)
        assertEquals("Old Docks", vm.uiState.value.current?.lorebook?.name)
        assertNull(vm.uiState.value.savingName)
    }
}
