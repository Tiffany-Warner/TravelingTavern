package com.tiffles.travelingtavern.ui.chat.voice

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import com.tiffles.travelingtavern.domain.model.voice.PlayingEnd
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
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
    data class Kept(
        val recording: VoiceRecording,
        val problem: VoiceNoteProblem? = null,
        val isPlaying: Boolean = false,
        /** How far it has played: where Play goes on. */
        val played: Duration = Duration.ZERO,
        /** What is sent, once it was asked for: what was heard, or the user's own correction. */
        val words: String? = null,
        /** The user opened the words; without [words] they are still being made. */
        val showsWords: Boolean = false,
        /** The text in the sheet Fix the text; null while it is closed. */
        val fixing: String? = null
    ) : VoiceNoteUiState {
        /** The recording was turned into text, or can be: without that there is nothing to open. */
        val canShowWords: Boolean get() = problem == null || words != null

        val canSaveFix: Boolean get() = !fixing.isNullOrBlank() && fixing.trim() != words?.trim()
    }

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
 * The user's own voice note in Chat, from the tap on the microphone until its message is in the chat. However a recording
 * ends, it is kept, and nothing is sent without a tap on Send, or on Try again after one. It is turned into text at the
 * first tap that needs the words, once. The recording stays until it was sent, thrown away, or its chat isn't the open one
 * any more. The words are the user's private text: only here, never logged or saved.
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
    private var stopped = CompletableDeferred<Unit>()

    /** Turning the kept recording into text, beside [job]: listening doesn't stop it. Null before the first tap that needs the words, and after a failure. */
    private var hearing: Deferred<HeardResult>? = null

    /** Shows what [hearing] ends with. */
    private var showing: Job? = null

    /** The words were last asked for only to look at them, so Try again must not send them. */
    private var isOnlyLooking = false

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
     * A tap on the microphone in the chat [chatFile]: records at once, or asks for the permission first. Not without a
     * model: the note couldn't be sent.
     */
    fun start(chatFile: String, mayRecord: Boolean) {
        if (state.value != VoiceNoteUiState.Idle || job?.isActive == true) return
        chat = ChatRef(characterId, chatFile)
        begin(mayRecord)
    }

    /** Record again: the kept recording goes as soon as the new one can start. */
    fun recordAgain(mayRecord: Boolean) {
        if (state.value !is VoiceNoteUiState.Kept) return
        pause()
        begin(mayRecord)
    }

    /** The user allowed the microphone, for the tap in the chat [chatFile] that asked for it. */
    fun onMicrophoneAllowed(chatFile: String) {
        if (state.value is VoiceNoteUiState.Kept) recordAgain(mayRecord = true) else start(chatFile, mayRecord = true)
    }

    private fun begin(mayRecord: Boolean) {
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
        forget()
        stopped = CompletableDeferred()
        state.value = VoiceNoteUiState.Recording()
        val result = notes.record(stopped) { length, level ->
            state.update { if (it is VoiceNoteUiState.Recording) VoiceNoteUiState.Recording(length, (it.levels + level).takeLast(SHOWN_LEVELS)) else it }
        }
        when (result) {
            is RecordingResult.Recorded -> state.value = VoiceNoteUiState.Kept(result.recording)
            RecordingResult.TooShort -> close()
            RecordingResult.Failed -> {
                close()
                _events.trySend(VoiceNoteEvent.NotRecorded)
            }
        }
    }

    /** Stop: ends the recording and keeps it. */
    fun stop() {
        stopped.complete(Unit)
    }

    /** Send: one try. Waits for the words when they are still being made. */
    fun send() {
        val kept = state.value as? VoiceNoteUiState.Kept ?: return
        job?.cancel()
        showing?.cancel()
        isOnlyLooking = false
        job = viewModelScope.launch { deliver(kept.copy(isPlaying = false, problem = null, fixing = null)) }
    }

    /** Try again: only what the user had tapped before it went wrong. */
    fun tryAgain() {
        if (isOnlyLooking) showWords() else send()
    }

    private suspend fun deliver(kept: VoiceNoteUiState.Kept) {
        val chat = chat ?: return
        val recording = kept.recording
        state.value = VoiceNoteUiState.Sending(recording)
        val words = kept.words ?: when (val heard = hear(recording)) {
            is HeardResult.Words -> heard.text
            else -> {
                state.value = kept.notHeard(heard)
                return
            }
        }
        val result = notes.send(chat, recording, words)
        val back = kept.copy(words = words)
        when (result) {
            VoiceNoteSendResult.Sent -> {
                forget()
                close()
                _events.trySend(VoiceNoteEvent.Sent)
            }
            VoiceNoteSendResult.NotSent -> state.value = back.copy(problem = VoiceNoteProblem.NotSent)
            VoiceNoteSendResult.ChatLoading -> state.value = back.copy(problem = VoiceNoteProblem.ChatLoading)
            VoiceNoteSendResult.ChatNotLoaded -> state.value = back.copy(problem = VoiceNoteProblem.ChatNotLoaded)
            VoiceNoteSendResult.NotConnected -> {
                state.value = back
                _events.trySend(VoiceNoteEvent.NotConnected)
            }
        }
    }

    /** What is in [recording], from the request that was already made for it, if any. After a failure the next tap makes a new one. */
    private suspend fun hear(recording: VoiceRecording): HeardResult {
        val request = hearing ?: viewModelScope.async { notes.textOf(recording) }.also { hearing = it }
        val heard = request.await()
        if (heard !is HeardResult.Words && hearing === request) hearing = null
        return heard
    }

    /** The bar with why there are no words. */
    private fun VoiceNoteUiState.Kept.notHeard(result: HeardResult) = copy(
        showsWords = false,
        problem = when (result) {
            HeardResult.NoWords -> VoiceNoteProblem.NoWords
            HeardResult.Unavailable -> VoiceNoteProblem.CannotHear
            HeardResult.Failed, is HeardResult.Words -> VoiceNoteProblem.NotHeard
        }
    )

    /** The arrow: opens the words, which are made now if they never were, or closes them. */
    fun toggleWords() {
        val kept = state.value as? VoiceNoteUiState.Kept ?: return
        if (kept.showsWords) state.value = kept.copy(showsWords = false) else showWords()
    }

    private fun showWords() {
        val kept = state.value as? VoiceNoteUiState.Kept ?: return
        if (kept.words != null) {
            state.value = kept.copy(showsWords = true)
            return
        }
        state.value = kept.copy(showsWords = true, problem = null)
        isOnlyLooking = true
        // Closed and opened again while they are being made.
        if (showing?.isActive == true) return
        showing = viewModelScope.launch {
            val heard = hear(kept.recording)
            state.update {
                when {
                    it !is VoiceNoteUiState.Kept || it.recording.id != kept.recording.id -> it
                    heard is HeardResult.Words -> it.copy(words = heard.text)
                    else -> it.notHeard(heard)
                }
            }
        }
    }

    /** Opens Fix the text with the words. */
    fun fixWords() = updateKept { it.copy(fixing = it.words) }

    fun onFixChange(text: String) = updateKept { if (it.fixing == null) it else it.copy(fixing = text) }

    fun saveFix() = updateKept { if (it.canSaveFix) it.copy(words = it.fixing?.trim(), fixing = null) else it }

    fun closeFix() = updateKept { it.copy(fixing = null) }

    private fun updateKept(change: (VoiceNoteUiState.Kept) -> VoiceNoteUiState.Kept) =
        state.update { if (it is VoiceNoteUiState.Kept) change(it) else it }

    /** Play, from where Pause left it, or Pause on a recording that is kept. */
    fun togglePlay() {
        val kept = state.value as? VoiceNoteUiState.Kept ?: return
        if (kept.isPlaying) return pause()
        job?.cancel()
        state.value = kept.copy(isPlaying = true)
        job = viewModelScope.launch {
            val end = notes.play(kept.recording, kept.played) { played -> updateKept { it.copy(played = played) } }
            updateKept { it.copy(isPlaying = false, played = if (end == PlayingEnd.Finished) Duration.ZERO else it.played) }
        }
    }

    /** Stops playing, and a tap on Record again that still waits for the connection. */
    private fun pause() {
        job?.cancel()
        updateKept { it.copy(isPlaying = false) }
    }

    /** The bar isn't on view any more, for example in the background: a recording ends and is kept, and nothing plays. */
    fun onBarHidden() {
        when (state.value) {
            is VoiceNoteUiState.Recording -> stop()
            is VoiceNoteUiState.Kept -> pause()
            // A tap that still waits for the connection must not open the microphone now.
            VoiceNoteUiState.Idle -> job?.cancel()
            is VoiceNoteUiState.Sending -> Unit
        }
    }

    /** The trash can, X, or the chat was left: throws the recording away and calls off sending it. A message that is in the chat stays. */
    fun discard() {
        job?.cancel()
        forget()
        close()
    }

    /** Lets go of the recording in the bar and of what is being made of it. Cancelled, nothing is left of one that still runs. */
    private fun forget() {
        showing?.cancel()
        hearing?.cancel()
        hearing = null
        isOnlyLooking = false
        when (val now = state.value) {
            is VoiceNoteUiState.Kept -> notes.discard(now.recording)
            is VoiceNoteUiState.Sending -> notes.discard(now.recording)
            VoiceNoteUiState.Idle, is VoiceNoteUiState.Recording -> Unit
        }
    }

    private fun close() {
        state.value = VoiceNoteUiState.Idle
        chat = null
    }

    override fun onCleared() = discard()

    internal companion object {
        val CONNECTION_LIMIT = 1.seconds

        /** More bars than fit beside the time on an upright phone. */
        const val SHOWN_LEVELS = 60
    }
}
