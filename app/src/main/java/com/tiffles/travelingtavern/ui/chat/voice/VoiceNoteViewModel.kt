package com.tiffles.travelingtavern.ui.chat.voice

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import com.tiffles.travelingtavern.domain.model.voice.RecordingResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceNoteSendResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceRecording
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.LeaseRepository
import com.tiffles.travelingtavern.domain.repository.OwnVoiceNoteRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Why a voice note wasn't sent. */
enum class VoiceNoteProblem { NoWords, NotHeard, CannotHear, NotSent, ChatLoading, ChatNotLoaded }

/** What the recording bar shows, in place of the message field. */
sealed interface VoiceNoteUiState {
    /** No bar: the message field shows. */
    data object Idle : VoiceNoteUiState

    /** [levels]: how loud the last moments were, from 0 to 100, the newest last. */
    data class Recording(val length: Duration = Duration.ZERO, val levels: List<Int> = emptyList()) : VoiceNoteUiState

    /** Recorded and waiting for a tap: ready to send, or with what went wrong. */
    data class Kept(val recording: VoiceRecording, val problem: VoiceNoteProblem? = null, val isPlaying: Boolean = false) : VoiceNoteUiState

    data class Sending(val recording: VoiceRecording) : VoiceNoteUiState
}

/** One-shot things for the Chat screen to do. */
sealed interface VoiceNoteEvent {
    data object AskForMicrophone : VoiceNoteEvent
    data object NotRecorded : VoiceNoteEvent
    data object NotConnected : VoiceNoteEvent

    /** The message is in the chat, and its reply is asked for. */
    data object Sent : VoiceNoteEvent
}

/**
 * The user's own voice note in Chat, from the tap on the chip until its message is in the chat. Nothing is sent without a
 * tap on Send or Try again. The recording stays until it was sent, thrown away, or its chat isn't the open one any more.
 */
@HiltViewModel
class VoiceNoteViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val notes: OwnVoiceNoteRepository,
    private val connections: ApiConnectionRepository,
    private val voices: VoiceRepository,
    chats: ChatSessionRepository,
    lease: LeaseRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    private val state = MutableStateFlow<VoiceNoteUiState>(VoiceNoteUiState.Idle)
    val uiState: StateFlow<VoiceNoteUiState> = state.asStateFlow()

    private val _events = Channel<VoiceNoteEvent>(Channel.BUFFERED)
    val events: Flow<VoiceNoteEvent> = _events.receiveAsFlow()

    // All main thread only, for the note in the bar.

    /** What runs for it: the recording, sending or playing. */
    private var job: Job? = null
    private var chat: ChatRef? = null

    /** Ends the recording. */
    private var stop = CompletableDeferred<Unit>()

    /** Send was tapped while recording, so it isn't kept in the bar first. */
    private var isSentAfterwards = false

    /** What was heard, so another try after a failed send doesn't turn it into text again. */
    private var words: String? = null

    init {
        viewModelScope.launch {
            chats.chatChanges.collect { open ->
                val mine = chat ?: return@collect
                if (open.chatFile != null && (open.characterId != mine.characterId || open.chatFile != mine.chatFile)) discard()
            }
        }
        viewModelScope.launch {
            // The cover over the whole app hides the bar.
            lease.status.collect { if (it is LeaseStatus.Parked || it is LeaseStatus.VersionMismatch) onBarHidden() }
        }
    }

    /**
     * A tap on the chip in the chat [chatFile]: records at once, or asks for the microphone first. Not without a model:
     * the note couldn't be sent.
     */
    fun start(chatFile: String, mayRecord: Boolean) {
        if (state.value != VoiceNoteUiState.Idle || job?.isActive == true) return
        chat = ChatRef(characterId, chatFile)
        job = viewModelScope.launch {
            // Not known yet: the page checks again before it sends.
            val connection = withTimeoutOrNull(CONNECTION_LIMIT) { connections.connection.first { it != null } }
            when {
                connection?.connected == false -> _events.trySend(VoiceNoteEvent.NotConnected)
                !mayRecord -> _events.trySend(VoiceNoteEvent.AskForMicrophone)
                else -> record()
            }
        }
    }

    private suspend fun record() {
        voices.stopVoiceNote()
        stop = CompletableDeferred()
        isSentAfterwards = false
        words = null
        state.value = VoiceNoteUiState.Recording()
        val result = notes.record(stop) { length, level ->
            state.update { if (it is VoiceNoteUiState.Recording) VoiceNoteUiState.Recording(length, (it.levels + level).takeLast(SHOWN_LEVELS)) else it }
        }
        when (result) {
            is RecordingResult.Recorded -> if (isSentAfterwards) deliver(result.recording) else keep(result.recording)
            RecordingResult.TooShort -> close()
            RecordingResult.Failed -> {
                close()
                _events.trySend(VoiceNoteEvent.NotRecorded)
            }
        }
    }

    /** Send or Try again: one try. */
    fun send() {
        when (val now = state.value) {
            is VoiceNoteUiState.Recording -> {
                isSentAfterwards = true
                stop.complete(Unit)
            }
            is VoiceNoteUiState.Kept -> {
                job?.cancel()
                job = viewModelScope.launch { deliver(now.recording) }
            }
            VoiceNoteUiState.Idle, is VoiceNoteUiState.Sending -> Unit
        }
    }

    private suspend fun deliver(recording: VoiceRecording) {
        val chat = chat ?: return
        state.value = VoiceNoteUiState.Sending(recording)
        val heard = words ?: when (val result = notes.textOf(recording)) {
            is HeardResult.Words -> result.text
            HeardResult.NoWords -> return keep(recording, VoiceNoteProblem.NoWords)
            HeardResult.Unavailable -> return keep(recording, VoiceNoteProblem.CannotHear)
            HeardResult.Failed -> return keep(recording, VoiceNoteProblem.NotHeard)
        }
        words = heard
        when (notes.send(chat, recording, heard)) {
            VoiceNoteSendResult.Sent -> {
                notes.discard(recording)
                close()
                _events.trySend(VoiceNoteEvent.Sent)
            }
            VoiceNoteSendResult.NotSent -> keep(recording, VoiceNoteProblem.NotSent)
            VoiceNoteSendResult.ChatLoading -> keep(recording, VoiceNoteProblem.ChatLoading)
            VoiceNoteSendResult.ChatNotLoaded -> keep(recording, VoiceNoteProblem.ChatNotLoaded)
            VoiceNoteSendResult.NotConnected -> {
                keep(recording)
                _events.trySend(VoiceNoteEvent.NotConnected)
            }
        }
    }

    private fun keep(recording: VoiceRecording, problem: VoiceNoteProblem? = null) {
        state.value = VoiceNoteUiState.Kept(recording, problem)
    }

    /** Play or Stop on a recording that is kept. */
    fun togglePlay() {
        val kept = state.value as? VoiceNoteUiState.Kept ?: return
        job?.cancel()
        state.value = kept.copy(isPlaying = !kept.isPlaying)
        if (kept.isPlaying) return
        job = viewModelScope.launch {
            notes.play(kept.recording)
            state.update { if (it is VoiceNoteUiState.Kept) it.copy(isPlaying = false) else it }
        }
    }

    /** The bar isn't on view any more, for example in the background: a recording ends and is kept, and nothing plays. */
    fun onBarHidden() {
        when (val now = state.value) {
            is VoiceNoteUiState.Recording -> stop.complete(Unit)
            is VoiceNoteUiState.Kept -> if (now.isPlaying) togglePlay()
            // A tap that still waits for the connection must not open the microphone now.
            VoiceNoteUiState.Idle -> job?.cancel()
            is VoiceNoteUiState.Sending -> Unit
        }
    }

    /** X, or the chat was left: throws the recording away and calls off sending it. A message that is in the chat stays. */
    fun discard() {
        job?.cancel()
        when (val now = state.value) {
            is VoiceNoteUiState.Kept -> notes.discard(now.recording)
            is VoiceNoteUiState.Sending -> notes.discard(now.recording)
            // Cancelled, nothing is left of a recording.
            VoiceNoteUiState.Idle, is VoiceNoteUiState.Recording -> Unit
        }
        close()
    }

    private fun close() {
        state.value = VoiceNoteUiState.Idle
        chat = null
        words = null
    }

    override fun onCleared() = discard()

    internal companion object {
        val CONNECTION_LIMIT = 1.seconds

        /** More bars than fit beside the time on an upright phone. */
        const val SHOWN_LEVELS = 60
    }
}
