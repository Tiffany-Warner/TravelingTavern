package com.tiffles.travelingtavern.ui.chat.voice

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeChatSessionRepository
import com.tiffles.travelingtavern.domain.FakeLeaseRepository
import com.tiffles.travelingtavern.domain.FakeOwnVoiceNoteRepository
import com.tiffles.travelingtavern.domain.FakeVoiceRepository
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import com.tiffles.travelingtavern.domain.model.voice.PlayingEnd
import com.tiffles.travelingtavern.domain.model.voice.RecordingResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceNoteSendResult
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState.Idle
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState.Kept
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState.Recording
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState.Sending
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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceNoteViewModelTest {

    private val notes = FakeOwnVoiceNoteRepository()
    private val connections = FakeApiConnectionRepository().apply { connection.value = connection(connected = true) }
    private val voices = FakeVoiceRepository()
    private val chats = FakeChatSessionRepository()
    private val lease = FakeLeaseRepository()
    private val dispatcher = UnconfinedTestDispatcher()
    private val events = mutableListOf<VoiceNoteEvent>()
    private val here = ChatRef("Theo.png", "Theo - 1")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun connection(connected: Boolean): ApiConnection = mockk { every { this@mockk.connected } returns connected }

    private fun TestScope.viewModel() = VoiceNoteViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to here.characterId)), notes, connections, voices, chats, lease
    ).also { vm -> backgroundScope.launch(dispatcher) { vm.events.collect { events += it } } }

    private fun TestScope.recordingViewModel() = viewModel().also { it.start(here.chatFile, mayRecord = true) }

    /** Recorded and stopped. */
    private fun TestScope.keptViewModel() = recordingViewModel().also { it.stop() }

    /** With its words, after a send that didn't work. */
    private val sendable get() = Kept(notes.recording, words = "I made it home.")

    private val VoiceNoteViewModel.state get() = uiState.value

    @Test
    fun `a tap records at once, Stop keeps it, and Send sends the words in that chat`() = runTest(dispatcher) {
        val vm = viewModel()
        assertEquals(Idle, vm.state)
        vm.start(here.chatFile, mayRecord = true)
        assertEquals("a voice note that plays stops", 1, voices.stops)
        notes.onHeard(1.seconds, 40)
        notes.onHeard(2.seconds, 60)
        assertEquals(Recording(2.seconds, listOf(40, 60)), vm.state)

        vm.send()
        assertTrue("there is no Send while recording", vm.state is Recording)
        vm.stop()
        assertEquals(Kept(notes.recording), vm.state)
        assertEquals("nothing is asked for or sent before a tap", 0, notes.heardTimes + notes.sent.size)

        notes.sendGate = CompletableDeferred()
        vm.send()
        assertEquals(Sending(notes.recording), vm.state)
        assertEquals(listOf(here to "I made it home."), notes.sent)
        assertTrue("kept until it is sent", notes.discarded.isEmpty())

        notes.sendGate?.complete(Unit)
        assertEquals(Idle, vm.state)
        assertEquals(listOf(notes.recording), notes.discarded)
        assertEquals(listOf<VoiceNoteEvent>(VoiceNoteEvent.Sent), events)
    }

    @Test
    fun `recording needs a connected model first, and then the microphone permission`() = runTest(dispatcher) {
        val vm = viewModel()
        connections.connection.value = connection(connected = false)
        vm.start(here.chatFile, mayRecord = false)
        connections.connection.value = connection(connected = true)
        vm.start(here.chatFile, mayRecord = false)
        assertEquals(listOf(VoiceNoteEvent.NotConnected, VoiceNoteEvent.AskForMicrophone), events)
        assertEquals(0, notes.recordings)
        assertEquals(Idle, vm.state)
    }

    @Test
    fun `a tap waits a moment while the connection is unknown, and two taps make one recording`() = runTest(dispatcher) {
        connections.connection.value = null
        val vm = recordingViewModel()
        vm.start(here.chatFile, mayRecord = true)
        assertEquals(0, notes.recordings)
        advanceTimeBy(VoiceNoteViewModel.CONNECTION_LIMIT + 1.milliseconds)
        assertEquals("one recording for two taps", 1, notes.recordings)
        assertTrue(vm.state is Recording)
    }

    @Test
    fun `a tap that waits for the connection doesn't record once the bar is hidden or the chat changed`() = runTest(dispatcher) {
        connections.connection.value = null
        val vm = recordingViewModel()
        vm.onBarHidden()
        advanceTimeBy(2.seconds)
        vm.start(here.chatFile, mayRecord = true)
        chats.chatChanges.emit(OpenChat(here.characterId, "Theo - 2"))
        advanceTimeBy(2.seconds)
        assertEquals(0, notes.recordings)
        assertEquals(Idle, vm.state)
    }

    @Test
    fun `a recording under a second is dropped silently, and a microphone that fails shows a message`() = runTest(dispatcher) {
        notes.recorded = RecordingResult.TooShort
        val vm = recordingViewModel()
        vm.stop()
        assertEquals(Idle, vm.state)
        assertTrue(events.isEmpty())

        notes.recorded = RecordingResult.Failed
        vm.start(here.chatFile, mayRecord = true)
        vm.stop()
        assertEquals(Idle, vm.state)
        assertEquals(listOf<VoiceNoteEvent>(VoiceNoteEvent.NotRecorded), events)
        assertEquals(0, notes.heardTimes)
    }

    @Test
    fun `a recording that can't be turned into text stays in the bar with the reason, and isn't sent`() = runTest(dispatcher) {
        val problems = mapOf(
            HeardResult.NoWords to VoiceNoteProblem.NoWords,
            HeardResult.Failed to VoiceNoteProblem.NotHeard,
            HeardResult.Unavailable to VoiceNoteProblem.CannotHear
        )
        val vm = keptViewModel()
        problems.forEach { (heard, problem) ->
            notes.heard = heard
            if (heard == HeardResult.NoWords) vm.send() else vm.tryAgain()
            assertEquals(Kept(notes.recording, problem), vm.state)
        }
        assertTrue(notes.sent.isEmpty())
        assertTrue(notes.discarded.isEmpty())
        assertEquals("one try for each tap", problems.size, notes.heardTimes)
    }

    @Test
    fun `a send that failed is tried again with the same words`() = runTest(dispatcher) {
        notes.result = VoiceNoteSendResult.NotSent
        val vm = keptViewModel()
        vm.send()
        assertEquals(sendable.copy(problem = VoiceNoteProblem.NotSent), vm.state)

        notes.result = VoiceNoteSendResult.ChatLoading
        vm.tryAgain()
        assertEquals(sendable.copy(problem = VoiceNoteProblem.ChatLoading), vm.state)

        notes.result = VoiceNoteSendResult.ChatNotLoaded
        vm.tryAgain()
        assertEquals(sendable.copy(problem = VoiceNoteProblem.ChatNotLoaded), vm.state)

        notes.result = VoiceNoteSendResult.NotConnected
        vm.tryAgain()
        assertEquals(sendable, vm.state)
        assertEquals(listOf<VoiceNoteEvent>(VoiceNoteEvent.NotConnected), events)

        notes.result = VoiceNoteSendResult.Sent
        vm.send()
        assertEquals(Idle, vm.state)
        assertEquals(List(5) { here to "I made it home." }, notes.sent)
        assertEquals(1, notes.heardTimes)
    }

    @Test
    fun `X throws the recording away at every step`() = runTest(dispatcher) {
        val vm = recordingViewModel()
        vm.discard()
        assertEquals(Idle, vm.state)
        assertEquals(1, notes.cancelled)

        notes.hearGate = CompletableDeferred()
        vm.start(here.chatFile, mayRecord = true)
        vm.stop()
        vm.send()
        vm.discard()
        assertEquals(Idle, vm.state)
        assertEquals(2, notes.cancelled)
        assertTrue(notes.sent.isEmpty())

        notes.hearGate = null
        notes.sendGate = CompletableDeferred()
        vm.start(here.chatFile, mayRecord = true)
        vm.stop()
        vm.send()
        vm.discard()
        assertEquals(Idle, vm.state)
        assertEquals(3, notes.cancelled)

        vm.start(here.chatFile, mayRecord = true)
        vm.onBarHidden()
        vm.discard()
        assertEquals(Idle, vm.state)
        assertEquals(List(3) { notes.recording }, notes.discarded)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `hiding the app stops and keeps a recording, and a send that runs goes on`() = runTest(dispatcher) {
        val vm = recordingViewModel()
        vm.onBarHidden()
        assertEquals(Kept(notes.recording), vm.state)
        assertEquals(0, notes.heardTimes)

        notes.sendGate = CompletableDeferred()
        vm.send()
        vm.onBarHidden()
        assertEquals(Sending(notes.recording), vm.state)
        notes.sendGate?.complete(Unit)
        assertEquals(Idle, vm.state)
    }

    @Test
    fun `a screen that covers the app also stops and keeps the recording`() = runTest(dispatcher) {
        val vm = recordingViewModel()
        lease.status.value = LeaseStatus.Holder(busy = false, connected = true)
        assertTrue(vm.state is Recording)
        lease.status.value = LeaseStatus.Parked(ParkReason.Claiming)
        assertEquals(Kept(notes.recording), vm.state)
    }

    @Test
    fun `opening another chat deletes the recording, reading the same chat again doesn't`() = runTest(dispatcher) {
        val vm = keptViewModel()
        chats.chatChanges.emit(OpenChat(here.characterId, here.chatFile))
        chats.chatChanges.emit(OpenChat(null, null))
        assertEquals(Kept(notes.recording), vm.state)
        chats.chatChanges.emit(OpenChat(here.characterId, "Theo - 2"))
        assertEquals(Idle, vm.state)
        assertEquals(listOf(notes.recording), notes.discarded)
    }

    @Test
    fun `leaving Chat stops the recording and lets go of it`() = runTest(dispatcher) {
        val store = ViewModelStore()
        store.put("vm", recordingViewModel())
        store.clear()
        assertEquals(1, notes.cancelled)

        ViewModelStore().run { put("vm", keptViewModel()); clear() }
        assertEquals(listOf(notes.recording), notes.discarded)
    }

    @Test
    fun `Pause keeps the place, playing to the end starts over, and a phone call pauses`() = runTest(dispatcher) {
        val vm = keptViewModel()
        vm.togglePlay()
        notes.onPlayed(2.seconds)
        assertEquals(Kept(notes.recording, isPlaying = true, played = 2.seconds), vm.state)
        vm.togglePlay()
        assertEquals(Kept(notes.recording, played = 2.seconds), vm.state)
        assertEquals(1, notes.cancelled)

        vm.togglePlay()
        notes.onPlayed(3.seconds)
        notes.playing?.complete(PlayingEnd.Interrupted)
        assertEquals(Kept(notes.recording, played = 3.seconds), vm.state)

        vm.togglePlay()
        notes.playing?.complete(PlayingEnd.Failed)
        assertEquals("a refused Play keeps the place too", Kept(notes.recording, played = 3.seconds), vm.state)

        vm.togglePlay()
        notes.playing?.complete(PlayingEnd.Finished)
        assertEquals(Kept(notes.recording), vm.state)
        vm.togglePlay()
        assertEquals(listOf(0.seconds, 2.seconds, 3.seconds, 3.seconds, 0.seconds), notes.playedFrom)
    }

    @Test
    fun `leaving the app, Send, Record again and the trash can all stop the playing`() = runTest(dispatcher) {
        val vm = keptViewModel()
        vm.togglePlay()
        vm.onBarHidden()
        assertEquals(Kept(notes.recording), vm.state)
        assertEquals(1, notes.cancelled)

        vm.togglePlay()
        vm.send()
        assertEquals(2, notes.cancelled)
        assertEquals(Idle, vm.state)

        vm.start(here.chatFile, mayRecord = true)
        vm.stop()
        vm.togglePlay()
        vm.recordAgain(mayRecord = true)
        assertEquals(3, notes.cancelled)
        assertTrue(vm.state is Recording)

        vm.stop()
        vm.togglePlay()
        vm.discard()
        assertEquals(4, notes.cancelled)
        assertEquals(Idle, vm.state)
    }

    @Test
    fun `the arrow makes the text once, then shows or hides it, and sends nothing`() = runTest(dispatcher) {
        val vm = keptViewModel()
        notes.hearGate = CompletableDeferred()
        vm.toggleWords()
        assertEquals(Kept(notes.recording, showsWords = true), vm.state)
        vm.togglePlay()
        vm.toggleWords()
        vm.toggleWords()
        assertEquals("listening and hiding don't stop it", 0, notes.cancelled)
        vm.onBarHidden()
        notes.hearGate?.complete(Unit)
        assertEquals(sendable.copy(showsWords = true), vm.state)
        vm.toggleWords()
        assertEquals(sendable, vm.state)
        vm.toggleWords()
        assertEquals(1, notes.heardTimes)
        assertTrue(notes.sent.isEmpty())

        vm.send()
        assertEquals(listOf(here to "I made it home."), notes.sent)
        assertEquals("the same words", 1, notes.heardTimes)
    }

    @Test
    fun `Send waits for the words that are still being made`() = runTest(dispatcher) {
        val vm = keptViewModel()
        notes.hearGate = CompletableDeferred()
        vm.toggleWords()
        vm.send()
        assertEquals(Sending(notes.recording), vm.state)
        assertTrue(notes.sent.isEmpty())
        notes.hearGate?.complete(Unit)
        assertEquals(1, notes.heardTimes)
        assertEquals(1, notes.sent.size)
        assertEquals(Idle, vm.state)
    }

    @Test
    fun `Try again sends the voice note only when Send was tapped before`() = runTest(dispatcher) {
        val vm = keptViewModel()
        notes.heard = HeardResult.NoWords
        vm.toggleWords()
        assertEquals(Kept(notes.recording, VoiceNoteProblem.NoWords), vm.state)
        notes.heard = HeardResult.Words("I made it home.")
        vm.tryAgain()
        assertEquals(sendable.copy(showsWords = true), vm.state)
        assertTrue(notes.sent.isEmpty())
        assertEquals(2, notes.heardTimes)

        vm.recordAgain(mayRecord = true)
        vm.stop()
        notes.heard = HeardResult.Failed
        notes.hearGate = CompletableDeferred()
        vm.toggleWords()
        vm.send()
        notes.hearGate?.complete(Unit)
        assertEquals("Send was the last tap", Kept(notes.recording, VoiceNoteProblem.NotHeard), vm.state)
        notes.heard = HeardResult.Words("I made it home.")
        vm.tryAgain()
        assertEquals(1, notes.sent.size)
        assertEquals(4, notes.heardTimes)
    }

    @Test
    fun `a corrected text is what is sent, and only Save takes it`() = runTest(dispatcher) {
        val vm = keptViewModel()
        vm.toggleWords()
        vm.fixWords()
        val open = vm.state as Kept
        assertEquals("I made it home.", open.fixing)
        assertFalse("nothing changed", open.canSaveFix)
        vm.onFixChange(" ")
        assertFalse((vm.state as Kept).canSaveFix)
        vm.onFixChange("I made it.")
        vm.closeFix()
        assertEquals(sendable.copy(showsWords = true), vm.state)

        vm.fixWords()
        vm.onFixChange("I made it. ")
        vm.saveFix()
        assertEquals(sendable.copy(words = "I made it.", showsWords = true), vm.state)
        assertTrue(notes.sent.isEmpty())
        vm.send()
        assertEquals(listOf(here to "I made it."), notes.sent)
        assertEquals(1, notes.heardTimes)
    }

    @Test
    fun `Record again deletes the old recording and its text, and ignores text that arrives late`() = runTest(dispatcher) {
        val vm = keptViewModel()
        notes.hearGate = CompletableDeferred()
        vm.toggleWords()
        vm.recordAgain(mayRecord = true)
        assertTrue(vm.state is Recording)
        assertEquals(listOf(notes.recording), notes.discarded)
        assertEquals(1, notes.cancelled)
        vm.stop()
        notes.hearGate?.complete(Unit)
        assertEquals("hidden again, and not asked for", Kept(notes.recording), vm.state)
        assertEquals(1, notes.heardTimes)
    }

    @Test
    fun `Record again keeps the old recording until the new one can start`() = runTest(dispatcher) {
        val vm = keptViewModel()
        connections.connection.value = connection(connected = false)
        vm.recordAgain(mayRecord = true)
        connections.connection.value = null
        vm.recordAgain(mayRecord = true)
        vm.onBarHidden()
        advanceTimeBy(2.seconds)
        connections.connection.value = connection(connected = true)
        vm.recordAgain(mayRecord = false)
        assertEquals(listOf(VoiceNoteEvent.NotConnected, VoiceNoteEvent.AskForMicrophone), events)
        assertEquals(Kept(notes.recording), vm.state)
        assertTrue(notes.discarded.isEmpty())
        assertEquals(1, notes.recordings)

        vm.onMicrophoneAllowed(here.chatFile)
        assertTrue(vm.state is Recording)
        assertEquals(listOf(notes.recording), notes.discarded)
    }

    @Test
    fun `the wave keeps only the last moments`() = runTest(dispatcher) {
        val vm = recordingViewModel()
        repeat(VoiceNoteViewModel.SHOWN_LEVELS + 5) { notes.onHeard(1.seconds, it) }
        val levels = (vm.state as Recording).levels
        assertEquals(VoiceNoteViewModel.SHOWN_LEVELS, levels.size)
        assertEquals(5, levels.first())
    }
}
