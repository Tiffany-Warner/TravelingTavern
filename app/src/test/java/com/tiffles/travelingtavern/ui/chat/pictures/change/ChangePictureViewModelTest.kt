package com.tiffles.travelingtavern.ui.chat.pictures.change

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeChatPictureRepository
import com.tiffles.travelingtavern.domain.FakeChatSessionRepository
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.pictures.PictureCardTap
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureToChange
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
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
class ChangePictureViewModelTest {

    private val chat = ChatRef("Theo.png", "Theo - 1")
    private val pictures = FakeChatPictureRepository()
    private val chats = FakeChatSessionRepository()
    private val dispatcher = UnconfinedTestDispatcher()
    private val inMessage = PictureToChange.InMessage(chat, "d1", "Theo", "a red boat")
    private val failed = PictureToChange.Failed(chat, "c1", "Theo", "a red boat")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() =
        ChangePictureViewModel(SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to chat.characterId)), pictures, chats)

    @Test
    fun `Make another picture closes the sheet and the large view`() = runTest(dispatcher) {
        val vm = viewModel()
        val begun = mutableListOf<Unit>()
        backgroundScope.launch(dispatcher) { vm.begun.toList(begun) }
        vm.open(inMessage)
        vm.setText(" a blue boat ")
        vm.make()
        assertEquals(listOf(inMessage to "a blue boat"), pictures.changed)
        assertNull(vm.uiState.value)
        assertEquals(1, begun.size)
    }

    @Test
    fun `Change it on a failed picture's card opens the sheet with its text`() = runTest(dispatcher) {
        val vm = viewModel()
        val begun = mutableListOf<Unit>()
        backgroundScope.launch(dispatcher) { vm.begun.toList(begun) }
        pictures.cardTaps.emit(PictureCardTap.ChangeIt(failed.copy(chat = ChatRef("Ann.png", "Ann - 1"))))
        assertNull(vm.uiState.value)
        pictures.cardTaps.emit(PictureCardTap.ChangeIt(failed))
        assertEquals("a red boat", vm.uiState.value?.text)
        assertFalse(checkNotNull(vm.uiState.value).isAnother)
        vm.make()
        assertEquals(1, pictures.changed.size)
        assertTrue(begun.isEmpty())
    }

    @Test
    fun `a refusal keeps the text, and doesn't reopen a sheet that was closed`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(inMessage)
        vm.setText("a blue boat")
        pictures.start = PictureStart.Full
        vm.make()
        assertEquals(PictureStart.Full, vm.uiState.value?.problem)
        assertEquals("a blue boat", vm.uiState.value?.text)
        pictures.gate = CompletableDeferred()
        vm.make()
        vm.close()
        pictures.gate?.complete(Unit)
        assertNull(vm.uiState.value)
    }

    @Test
    fun `an empty text makes no picture, and the sheet closes when the chat changes`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(inMessage)
        vm.setText("  ")
        vm.make()
        assertTrue(pictures.changed.isEmpty())
        chats.chatChanges.emit(OpenChat("Theo.png", "Theo - 2"))
        assertNull(vm.uiState.value)
    }
}
