package com.tiffles.travelingtavern.ui.chat.voice

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteChange
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteTap
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.OwnVoiceNoteRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** What is open over the chat for a voice note that was misheard. */
sealed interface FixVoiceNoteUiState {
    data object Closed : FixVoiceNoteUiState

    /** The sheet with the text. [problem]: why it wasn't saved. */
    data class FixingText(
        val note: OwnVoiceNote,
        val text: String = note.text,
        val isSaving: Boolean = false,
        val problem: OwnVoiceNoteChange? = null
    ) : FixVoiceNoteUiState {
        /** There is a text, and it is another one. */
        val canSave: Boolean get() = !isSaving && text.isNotBlank() && text.trim() != note.text.trim()
    }

    /** The question before a voice note is deleted and recorded again. */
    data class RecordingAgain(val note: OwnVoiceNote, val isDeleting: Boolean = false) : FixVoiceNoteUiState
}

/** One-shot things for the Chat screen to do. */
sealed interface FixVoiceNoteEvent {
    /** The text is saved, and a new reply is on its way. */
    data object ReplyAsked : FixVoiceNoteEvent

    /** Record again while the recording bar has something in it. */
    data object BarInUse : FixVoiceNoteEvent
    data object AskForMicrophone : FixVoiceNoteEvent
    data object MicrophoneRefused : FixVoiceNoteEvent

    /** The voice note is gone, so a new one can be recorded in [chatFile]. */
    data class Record(val chatFile: String) : FixVoiceNoteEvent

    /** [change] says what went wrong, with nothing open that could. */
    data class NotDone(val change: OwnVoiceNoteChange) : FixVoiceNoteEvent
}

/**
 * Fix the text and Record again for the user's voice notes in Chat. Each does one try per tap. A voice note is only deleted
 * once a new one could be recorded and sent: with a model connected and the microphone allowed.
 */
@HiltViewModel
class FixVoiceNoteViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val notes: OwnVoiceNoteRepository,
    private val connections: ApiConnectionRepository,
    chats: ChatSessionRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    /** The taps in this screen's chat. */
    val taps: Flow<OwnVoiceNoteTap> = notes.taps.filter { it.note.chat.characterId == characterId }

    private val state = MutableStateFlow<FixVoiceNoteUiState>(FixVoiceNoteUiState.Closed)
    val uiState: StateFlow<FixVoiceNoteUiState> = state.asStateFlow()

    private val _events = Channel<FixVoiceNoteEvent>(Channel.BUFFERED)
    val events: Flow<FixVoiceNoteEvent> = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            chats.chatChanges.collect { open ->
                val mine = noteOf(state.value)?.chat ?: return@collect
                if (open.chatFile != null && (open.characterId != mine.characterId || open.chatFile != mine.chatFile)) close()
            }
        }
    }

    private fun noteOf(state: FixVoiceNoteUiState): OwnVoiceNote? = when (state) {
        FixVoiceNoteUiState.Closed -> null
        is FixVoiceNoteUiState.FixingText -> state.note
        is FixVoiceNoteUiState.RecordingAgain -> state.note
    }

    /** [isBarInUse]: there is a recording in the bar, so a new one can't be made now. */
    fun onTap(tap: OwnVoiceNoteTap, isBarInUse: Boolean) {
        if (state.value != FixVoiceNoteUiState.Closed) return
        when (tap) {
            is OwnVoiceNoteTap.FixText -> state.value = FixVoiceNoteUiState.FixingText(tap.note)
            is OwnVoiceNoteTap.RecordAgain ->
                if (isBarInUse) _events.trySend(FixVoiceNoteEvent.BarInUse) else state.value = FixVoiceNoteUiState.RecordingAgain(tap.note)
        }
    }

    fun onTextChange(text: String) {
        val now = state.value as? FixVoiceNoteUiState.FixingText ?: return
        if (!now.isSaving) state.value = now.copy(text = text)
    }

    /** Get a new reply ([wantsReply]) or Only save the text. */
    fun save(wantsReply: Boolean) {
        val now = state.value as? FixVoiceNoteUiState.FixingText ?: return
        if (!now.canSave || (wantsReply && !now.note.isLatest)) return
        val saving = now.copy(isSaving = true, problem = null)
        state.value = saving
        viewModelScope.launch {
            val change = notes.fixText(now.note, now.text.trim(), wantsReply)
            val isShown = state.value == saving
            when {
                change == OwnVoiceNoteChange.Done && wantsReply -> _events.trySend(FixVoiceNoteEvent.ReplyAsked)
                change == OwnVoiceNoteChange.Done -> Unit
                isShown && change != OwnVoiceNoteChange.NoReply -> {
                    state.value = saving.copy(isSaving = false, problem = change)
                    return@launch
                }
                else -> _events.trySend(FixVoiceNoteEvent.NotDone(change))
            }
            if (isShown) close()
        }
    }

    /** Delete and record. [mayRecord]: the app may use the microphone. */
    fun deleteAndRecord(mayRecord: Boolean) {
        val now = state.value as? FixVoiceNoteUiState.RecordingAgain ?: return
        if (now.isDeleting) return
        state.value = now.copy(isDeleting = true)
        viewModelScope.launch {
            val connection = withTimeoutOrNull(VoiceNoteViewModel.CONNECTION_LIMIT) { connections.connection.first { it != null } }
            when {
                connection?.connected == false -> finish(FixVoiceNoteEvent.NotDone(OwnVoiceNoteChange.NotConnected))
                mayRecord -> delete(now.note)
                else -> _events.trySend(FixVoiceNoteEvent.AskForMicrophone)
            }
        }
    }

    /** The answer to the question for the microphone. */
    fun onMicrophoneAnswer(isGranted: Boolean) {
        val now = state.value as? FixVoiceNoteUiState.RecordingAgain ?: return
        if (isGranted) viewModelScope.launch { delete(now.note) } else finish(FixVoiceNoteEvent.MicrophoneRefused)
    }

    private suspend fun delete(note: OwnVoiceNote) {
        val change = notes.delete(note)
        finish(if (change == OwnVoiceNoteChange.Done) FixVoiceNoteEvent.Record(note.chat.chatFile) else FixVoiceNoteEvent.NotDone(change))
    }

    private fun finish(event: FixVoiceNoteEvent) {
        close()
        _events.trySend(event)
    }

    /** Back, a swipe or a tap outside. A text that is being saved is saved all the same. */
    fun close() {
        state.value = FixVoiceNoteUiState.Closed
    }
}
