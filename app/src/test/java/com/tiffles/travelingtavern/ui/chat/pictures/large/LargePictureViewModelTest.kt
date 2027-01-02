package com.tiffles.travelingtavern.ui.chat.pictures.large

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeChatPictureRepository
import com.tiffles.travelingtavern.domain.FakeChatSessionRepository
import com.tiffles.travelingtavern.domain.model.chats.ChatActionResult
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.MessageAction
import com.tiffles.travelingtavern.domain.model.pictures.OpenPicture
import com.tiffles.travelingtavern.domain.model.pictures.PictureRemoval
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.ShownPicture
import com.tiffles.travelingtavern.domain.repository.PhonePictureRepository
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
class LargePictureViewModelTest {

    private val chat = ChatRef("Theo.png", "Theo - 1")
    private val pictures = FakeChatPictureRepository()
    private val chats = FakeChatSessionRepository()
    private val dispatcher = UnconfinedTestDispatcher()
    private val events = mutableListOf<LargePictureEvent>()
    private var phoneWorks = true
    private val taken = mutableListOf<String>()
    private val phone = object : PhonePictureRepository {
        override suspend fun savePhoto(path: String) = phoneWorks.also { taken += "save $path" }
        override suspend fun copy(path: String) = phoneWorks.also { taken += "copy $path" }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun open(index: Int, count: Int) =
        OpenPicture(chat, "d1", "Theo", index, List(count) { ShownPicture("p$it", "u$it", "shows $it") }, messageId = 4, isHidden = false)

    private fun TestScope.viewModel(picture: OpenPicture) = LargePictureViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to chat.characterId)), pictures, phone, chats
    ).also { vm ->
        backgroundScope.launch(dispatcher) { vm.events.collect { events += it } }
        vm.open(picture)
    }

    private val LargePictureViewModel.state get() = checkNotNull(uiState.value)

    @Test
    fun `the arrows stop at the first and last picture, and the chat shows the same one`() = runTest(dispatcher) {
        val vm = viewModel(open(1, 3))
        vm.next()
        vm.next()
        assertEquals(2, vm.state.picture.index)
        vm.previous()
        vm.previous()
        vm.previous()
        assertEquals(0, vm.state.picture.index)
        assertEquals(listOf(2, 1, 0), pictures.shown.map { it.index })
    }

    @Test
    fun `Save and Copy use the picture on screen and say whether it worked`() = runTest(dispatcher) {
        val vm = viewModel(open(1, 2))
        vm.save()
        vm.copy()
        phoneWorks = false
        vm.save()
        vm.copy()
        assertEquals(listOf("save p1", "copy p1", "save p1", "copy p1"), taken)
        assertEquals(listOf(LargePictureEvent.Saved, LargePictureEvent.Copied, LargePictureEvent.NotSaved, LargePictureEvent.NotCopied), events)
        assertFalse(vm.state.isTaking)
    }

    @Test
    fun `a picture is deleted only after the yes in the dialog`() = runTest(dispatcher) {
        val vm = viewModel(open(0, 2))
        vm.delete()
        vm.askToDelete()
        vm.keep()
        vm.delete()
        assertTrue(pictures.deleted.isEmpty())
    }

    @Test
    fun `after a delete the other pictures stay open, and deleting the last one closes the view`() = runTest(dispatcher) {
        val vm = viewModel(open(1, 2))
        pictures.removal = PictureRemoval.Done(open(0, 1))
        pictures.gate = CompletableDeferred()
        vm.askToDelete()
        vm.delete()
        vm.delete()
        vm.previous()
        vm.keep()
        assertTrue(vm.state.isDeleting)
        pictures.gate?.complete(Unit)
        assertEquals(LargePictureUiState(open(0, 1)), vm.state)
        assertTrue(events.isEmpty())
        pictures.removal = PictureRemoval.Done(null)
        vm.askToDelete()
        vm.delete()
        assertEquals(listOf<LargePictureEvent>(LargePictureEvent.Gone), events)
        assertEquals(listOf(1, 0), pictures.deleted.map { it.index })
        assertTrue(pictures.shown.isEmpty())
    }

    @Test
    fun `a delete that failed says why and leaves the picture`() = runTest(dispatcher) {
        val vm = viewModel(open(0, 1))
        pictures.removal = PictureRemoval.NotDone(PictureStart.Busy)
        vm.askToDelete()
        vm.delete()
        assertEquals(LargePictureUiState(open(0, 1)), vm.state)
        assertEquals(listOf<LargePictureEvent>(LargePictureEvent.NotDeleted(PictureStart.Busy)), events)
    }

    @Test
    fun `Hide from AI and Show to AI are sent once per tap`() = runTest(dispatcher) {
        val vm = viewModel(open(0, 2))
        chats.actionSuspends = true
        vm.toggleHidden()
        vm.toggleHidden()
        assertTrue(vm.state.isHiding)
        assertFalse(vm.state.picture.isHidden)
        vm.next()
        chats.releaseAction()
        assertEquals(LargePictureUiState(open(1, 2).copy(isHidden = true)), vm.state)
        vm.toggleHidden()
        assertEquals(LargePictureUiState(open(1, 2)), vm.state)
        assertEquals(listOf(Triple(4, "d1", MessageAction.Hide), Triple(4, "d1", MessageAction.Show)), chats.actions)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `a hide that failed says why and changes nothing`() = runTest(dispatcher) {
        val vm = viewModel(open(0, 1))
        listOf(ChatActionResult.Busy, ChatActionResult.TimedOut, ChatActionResult.Stale).forEach {
            chats.actionResult = it
            vm.toggleHidden()
            assertEquals(LargePictureUiState(open(0, 1)), vm.state)
        }
        assertEquals(listOf(PictureStart.Busy, PictureStart.Failed, PictureStart.Stale).map(LargePictureEvent::NotHidden), events)
        assertEquals(1, chats.reloadCalls)
    }

    @Test
    fun `a late answer about one picture doesn't change another`() = runTest(dispatcher) {
        val vm = viewModel(open(0, 1))
        chats.actionSuspends = true
        vm.toggleHidden()
        val other = open(0, 1).copy(sendDate = "d2", messageId = 6)
        vm.open(other)
        chats.releaseAction()
        assertEquals(LargePictureUiState(other), vm.state)
    }

    @Test
    fun `without a picture nothing shows, and Save and Delete do nothing`() = runTest(dispatcher) {
        val vm = LargePictureViewModel(
            SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to chat.characterId)), pictures, phone, chats
        )
        vm.save()
        vm.delete()
        assertNull(vm.uiState.value)
        assertTrue(taken.isEmpty())
    }
}
