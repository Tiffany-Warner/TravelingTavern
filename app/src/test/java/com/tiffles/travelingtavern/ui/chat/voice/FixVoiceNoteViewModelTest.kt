package com.tiffles.travelingtavern.ui.chat.voice

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeChatSessionRepository
import com.tiffles.travelingtavern.domain.FakeOwnVoiceNoteRepository
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteChange
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteTap
import com.tiffles.travelingtavern.ui.chat.voice.FixVoiceNoteUiState.Closed
import com.tiffles.travelingtavern.ui.chat.voice.FixVoiceNoteUiState.FixingText
import com.tiffles.travelingtavern.ui.chat.voice.FixVoiceNoteUiState.RecordingAgain
import com.tiffles.travelingtavern.ui.navigation.Routes
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class FixVoiceNoteViewModelTest {

    private val notes = FakeOwnVoiceNoteRepository()
    private val connections = FakeApiConnectionRepository().apply { connection.value = connection(connected = true) }
    private val chats = FakeChatSessionRepository()
    private val dispatcher = UnconfinedTestDispatcher()
    private val events = mutableListOf<FixVoiceNoteEvent>()
    private val note = OwnVoiceNote(ChatRef("Theo.png", "Theo - 1"), 3, "today", "I made it comb.", isLatest = true, replyBy = "Theo")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun connection(connected: Boolean): ApiConnection = mockk { every { this@mockk.connected } returns connected }

    private fun TestScope.viewModel() = FixVoiceNoteViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to note.chat.characterId)), notes, connections, chats
    ).also { vm -> backgroundScope.launch(dispatcher) { vm.events.collect { events += it } } }

    private fun TestScope.fixing(of: OwnVoiceNote = note) = viewModel().also { it.onTap(OwnVoiceNoteTap.FixText(of), isBarInUse = false) }

    private fun TestScope.recordingAgain() = viewModel().also { it.onTap(OwnVoiceNoteTap.RecordAgain(note), isBarInUse = false) }

    private val FixVoiceNoteViewModel.state get() = uiState.value
    private val FixVoiceNoteViewModel.fixing get() = uiState.value as FixingText

    @Test
    fun `recording again starts only in the chat it was asked for, with the app on screen`() {
        assertTrue(mayRecordNow(Lifecycle.State.STARTED, "Theo - 1", "Theo - 1"))
        assertFalse(mayRecordNow(Lifecycle.State.CREATED, "Theo - 1", "Theo - 1"))
        assertFalse(mayRecordNow(Lifecycle.State.RESUMED, "Theo - 2", "Theo - 1"))
        assertFalse(mayRecordNow(Lifecycle.State.RESUMED, null, "Theo - 1"))
    }

    @Test
    fun `only taps on a voice note in this chat open the sheet`() = runTest(dispatcher) {
        val seen = mutableListOf<OwnVoiceNoteTap>()
        val vm = viewModel()
        backgroundScope.launch(dispatcher) { vm.taps.collect { seen += it } }
        notes.taps.emit(OwnVoiceNoteTap.FixText(note.copy(chat = ChatRef("Mira.png", "Mira - 1"))))
        notes.taps.emit(OwnVoiceNoteTap.FixText(note))
        assertEquals(listOf<OwnVoiceNoteTap>(OwnVoiceNoteTap.FixText(note)), seen)
    }

    @Test
    fun `a voice note's text can't be saved while it is unchanged or empty`() = runTest(dispatcher) {
        val vm = fixing()
        assertEquals(note.text, vm.fixing.text)
        listOf(note.text, " ${note.text} ", "", "  ").forEach {
            vm.onTextChange(it)
            assertFalse(vm.fixing.canSave)
            vm.save(wantsReply = true)
            vm.save(wantsReply = false)
        }
        assertTrue(notes.fixes.isEmpty())
        vm.onTextChange("I made it home.")
        assertTrue(vm.fixing.canSave)
    }

    @Test
    fun `Get a new reply saves once, then the reply is on its way`() = runTest(dispatcher) {
        val vm = fixing()
        vm.onTextChange(" I made it home. ")
        notes.changeGate = CompletableDeferred()
        vm.save(wantsReply = true)
        vm.save(wantsReply = true)
        vm.save(wantsReply = false)
        vm.onTextChange("Something else")
        assertTrue(vm.fixing.isSaving)
        assertEquals(" I made it home. ", vm.fixing.text)
        assertTrue(events.isEmpty())
        notes.changeGate?.complete(Unit)
        assertEquals(listOf(Triple(note, "I made it home.", true)), notes.fixes)
        assertEquals(Closed, vm.state)
        assertEquals(listOf<FixVoiceNoteEvent>(FixVoiceNoteEvent.ReplyAsked), events)
    }

    @Test
    fun `an older voice note can only have its text saved, never a new reply`() = runTest(dispatcher) {
        val older = note.copy(isLatest = false)
        val vm = fixing(older)
        vm.onTextChange("I made it home.")
        vm.save(wantsReply = true)
        assertTrue(notes.fixes.isEmpty())
        vm.save(wantsReply = false)
        assertEquals(listOf(Triple(older, "I made it home.", false)), notes.fixes)
        assertEquals(Closed, vm.state)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `a text that couldn't be saved stays in the sheet with the reason`() = runTest(dispatcher) {
        val vm = fixing()
        vm.onTextChange("I made it home.")
        val problems = listOf(
            OwnVoiceNoteChange.Failed,
            OwnVoiceNoteChange.Busy,
            OwnVoiceNoteChange.Loading,
            OwnVoiceNoteChange.Stale,
            OwnVoiceNoteChange.NotConnected
        )
        problems.forEach {
            notes.change = it
            vm.save(wantsReply = true)
            assertEquals(FixingText(note, "I made it home.", problem = it), vm.state)
            assertTrue(vm.fixing.canSave)
        }
        assertTrue(events.isEmpty())
    }

    @Test
    fun `when the text was saved but no reply came, the sheet closes and a message says so`() = runTest(dispatcher) {
        val vm = fixing()
        vm.onTextChange("I made it home.")
        notes.change = OwnVoiceNoteChange.NoReply
        vm.save(wantsReply = true)
        assertEquals(Closed, vm.state)
        assertEquals(listOf<FixVoiceNoteEvent>(FixVoiceNoteEvent.NotDone(OwnVoiceNoteChange.NoReply)), events)
    }

    @Test
    fun `a failed save is reported after its sheet was closed, without touching a newly opened sheet`() = runTest(dispatcher) {
        val vm = fixing()
        vm.onTextChange("I made it home.")
        notes.changeGate = CompletableDeferred()
        notes.change = OwnVoiceNoteChange.Failed
        vm.save(wantsReply = false)
        vm.close()
        vm.onTap(OwnVoiceNoteTap.FixText(note), isBarInUse = false)
        notes.changeGate?.complete(Unit)
        assertEquals(FixingText(note), vm.state)
        assertEquals(listOf<FixVoiceNoteEvent>(FixVoiceNoteEvent.NotDone(OwnVoiceNoteChange.Failed)), events)
    }

    @Test
    fun `Record again deletes only after the question, and then records in that chat`() = runTest(dispatcher) {
        val vm = recordingAgain()
        assertEquals(RecordingAgain(note), vm.state)
        assertTrue(notes.deleted.isEmpty())
        notes.changeGate = CompletableDeferred()
        vm.deleteAndRecord(mayRecord = true)
        vm.deleteAndRecord(mayRecord = true)
        assertEquals(RecordingAgain(note, isDeleting = true), vm.state)
        assertTrue(events.isEmpty())
        notes.changeGate?.complete(Unit)
        assertEquals(listOf(note), notes.deleted)
        assertEquals(Closed, vm.state)
        assertEquals(listOf<FixVoiceNoteEvent>(FixVoiceNoteEvent.Record("Theo - 1")), events)
    }

    @Test
    fun `a delete that failed never records`() = runTest(dispatcher) {
        val changes = OwnVoiceNoteChange.entries - OwnVoiceNoteChange.Done
        changes.forEach {
            notes.change = it
            recordingAgain().also { vm ->
                vm.deleteAndRecord(mayRecord = true)
                assertEquals(Closed, vm.state)
            }
        }
        assertEquals(changes.map { FixVoiceNoteEvent.NotDone(it) }, events)
    }

    @Test
    fun `without a model or the microphone nothing is deleted`() = runTest(dispatcher) {
        connections.connection.value = connection(connected = false)
        recordingAgain().deleteAndRecord(mayRecord = true)
        connections.connection.value = connection(connected = true)
        val vm = recordingAgain()
        vm.deleteAndRecord(mayRecord = false)
        assertEquals(RecordingAgain(note, isDeleting = true), vm.state)
        vm.onMicrophoneAnswer(isGranted = false)
        assertEquals(Closed, vm.state)
        assertTrue(notes.deleted.isEmpty())
        assertEquals(
            listOf(FixVoiceNoteEvent.NotDone(OwnVoiceNoteChange.NotConnected), FixVoiceNoteEvent.AskForMicrophone, FixVoiceNoteEvent.MicrophoneRefused),
            events
        )
    }

    @Test
    fun `allowing the microphone continues with Record again, unless its question is gone`() = runTest(dispatcher) {
        val vm = recordingAgain()
        vm.deleteAndRecord(mayRecord = false)
        vm.onMicrophoneAnswer(isGranted = true)
        assertEquals(listOf(note), notes.deleted)
        viewModel().onMicrophoneAnswer(isGranted = true)
        assertEquals(1, notes.deleted.size)
    }

    @Test
    fun `Record again waits up to 2 seconds to learn whether a model is connected`() = runTest(dispatcher) {
        connections.connection.value = null
        recordingAgain().deleteAndRecord(mayRecord = true)
        assertTrue(notes.deleted.isEmpty())
        advanceTimeBy(2.seconds)
        assertEquals(1, notes.deleted.size)
    }

    @Test
    fun `Record again is refused while the recording bar is in use, but Fix the text isn't`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTap(OwnVoiceNoteTap.RecordAgain(note), isBarInUse = true)
        assertEquals(Closed, vm.state)
        assertEquals(listOf<FixVoiceNoteEvent>(FixVoiceNoteEvent.BarInUse), events)
        vm.onTap(OwnVoiceNoteTap.FixText(note), isBarInUse = true)
        assertEquals(FixingText(note), vm.state)
    }

    @Test
    fun `the sheet closes when another chat opens, not when the same chat is read again`() = runTest(dispatcher) {
        val vm = fixing()
        chats.chatChanges.emit(OpenChat(note.chat.characterId, null))
        chats.chatChanges.emit(OpenChat(note.chat.characterId, note.chat.chatFile))
        assertEquals(FixingText(note), vm.state)
        chats.chatChanges.emit(OpenChat(note.chat.characterId, "Theo - 2"))
        assertEquals(Closed, vm.state)
    }
}
