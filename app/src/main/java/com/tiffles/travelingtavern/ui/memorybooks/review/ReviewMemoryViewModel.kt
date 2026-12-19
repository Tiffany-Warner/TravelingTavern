package com.tiffles.travelingtavern.ui.memorybooks.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreviewAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryScene
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.ui.components.KeywordDraft
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What Review memory is waiting for after a tap. */
enum class ReviewBusy { Saving, TryingAgain, Discarding }

/** How Review memory ended: [Done] says nothing; the others tell Chat why nothing was saved. */
enum class ReviewMemoryEnd {
    Done,

    /** The preview went away without the app's answer (SillyTavern reloaded, Memory Books closed it, the page parked). */
    NotSaved,

    /** Memory Books ended a Try again without a new version. */
    NoNewVersion
}

sealed interface ReviewMemoryUiState {
    /** Before the first preview is read (a moment), or after the screen has ended. */
    data object Waiting : ReviewMemoryUiState

    /**
     * Memory Books' preview [previewId] with the user's edits. [titleLocked]: a tracker preview, whose
     * title is the tracker's name and can't change. [showDiscard]: Discard or Back asked first.
     */
    data class Reviewing(
        val previewId: Long,
        val title: String,
        val content: String,
        val keywords: KeywordDraft,
        val titleLocked: Boolean,
        val scene: MemoryScene,
        val busy: ReviewBusy? = null,
        val showDiscard: Boolean = false
    ) : ReviewMemoryUiState {
        /** Memory Books refuses an empty title or memory. */
        val canSave: Boolean get() = busy == null && title.isNotBlank() && content.isNotBlank()
    }
}

/**
 * Review memory: the user's edits of Memory Books' open preview, handed back to Memory Books with
 * one of its own buttons (Save, Try again, Discard). Nothing is ever sent without a tap.
 */
@HiltViewModel
class ReviewMemoryViewModel @Inject constructor(
    private val repository: MemoryBooksRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<ReviewMemoryUiState>(ReviewMemoryUiState.Waiting)
    val uiState: StateFlow<ReviewMemoryUiState> = _uiState.asStateFlow()

    private val _ended = Channel<ReviewMemoryEnd>(Channel.BUFFERED)

    /** One-shot: leave the screen; Chat says why when nothing was saved. */
    val ended: Flow<ReviewMemoryEnd> = _ended.receiveAsFlow()

    private val _actionFailed = Channel<Unit>(Channel.BUFFERED)

    /** One-shot: an answer couldn't reach SillyTavern; the screen keeps its edits. */
    val actionFailed: Flow<Unit> = _actionFailed.receiveAsFlow()

    private var hasEnded = false
    private var retryLimit: Job? = null

    init {
        viewModelScope.launch { repository.preview.collect(::onPreview) }
        viewModelScope.launch { repository.retryEnded.collect { if (busy() == ReviewBusy.TryingAgain) end(ReviewMemoryEnd.NoNewVersion) } }
    }

    fun onTitleChange(title: String) = edit { if (it.titleLocked) it else it.copy(title = title) }

    fun onContentChange(content: String) = edit { it.copy(content = content) }

    /** The keyword line's text after an edit (see [KeywordDraft.type]); returns the text that stays in it. */
    fun typeKeywords(line: String, pasted: Boolean): String {
        val state = _uiState.value as? ReviewMemoryUiState.Reviewing ?: return line
        if (state.busy != null) return state.keywords.line
        val keywords = state.keywords.type(line, pasted)
        _uiState.value = state.copy(keywords = keywords)
        return keywords.line
    }

    fun commitKeywordLine() = edit { it.copy(keywords = it.keywords.commitLine()) }

    fun removeKeyword(keyword: String) = edit { it.copy(keywords = it.keywords.remove(keyword)) }

    fun editKeyword(keyword: String) = edit { it.copy(keywords = it.keywords.edit(keyword)) }

    fun save() {
        val state = reviewing() ?: return
        if (!state.canSave) return
        val answer = MemoryPreviewAnswer.Save(state.title, state.content, state.keywords.committed)
        send(state, ReviewBusy.Saving, answer) { end(ReviewMemoryEnd.Done) }
    }

    /** Memory Books makes a new version; the screen waits for its new preview. */
    fun tryAgain() {
        val state = reviewing() ?: return
        if (state.busy != null) return
        send(state, ReviewBusy.TryingAgain, MemoryPreviewAnswer.TryAgain) { startRetryLimit() }
    }

    /**
     * Discard or Back. Asks first, unless nothing is waiting to be saved: during Try again the
     * old version is gone already, so the screen just closes (a new version opens from Chat again).
     */
    fun back() {
        val state = _uiState.value
        when {
            state !is ReviewMemoryUiState.Reviewing -> end(ReviewMemoryEnd.Done)
            state.busy == ReviewBusy.TryingAgain -> end(ReviewMemoryEnd.Done)
            state.busy != null -> Unit
            else -> _uiState.value = state.copy(showDiscard = true)
        }
    }

    fun keepReviewing() = _uiState.update { if (it is ReviewMemoryUiState.Reviewing) it.copy(showDiscard = false) else it }

    /** The dialog's Discard: Memory Books' Cancel, so nothing is saved. A preview already gone is just as discarded. */
    fun discard() {
        val state = reviewing() ?: return
        if (state.busy != null) return
        send(state.copy(showDiscard = false), ReviewBusy.Discarding, MemoryPreviewAnswer.Discard, onGone = { end(ReviewMemoryEnd.Done) }) {
            end(ReviewMemoryEnd.Done)
        }
    }

    private fun send(
        state: ReviewMemoryUiState.Reviewing,
        busy: ReviewBusy,
        answer: MemoryPreviewAnswer,
        onGone: () -> Unit = { end(ReviewMemoryEnd.NotSaved) },
        onSent: () -> Unit
    ) {
        _uiState.value = state.copy(busy = busy)
        viewModelScope.launch {
            repository.answer(state.previewId, answer)
                .onSuccess { onSent() }
                .onFailure { error ->
                    if ((error as? MemoryBooksException)?.failure == MemoryBooksFailure.Gone) {
                        onGone()
                    } else {
                        _uiState.update { if (it is ReviewMemoryUiState.Reviewing) it.copy(busy = null) else it }
                        _actionFailed.send(Unit)
                    }
                }
        }
    }

    private fun onPreview(preview: MemoryPreview?) {
        if (hasEnded) return
        val state = _uiState.value
        when {
            preview == null -> when ((state as? ReviewMemoryUiState.Reviewing)?.busy) {
                // The old version closes before the new one comes; a Save or Discard on its way ends with its
                // own answer, which tells a pressed button from a preview that went away first.
                ReviewBusy.TryingAgain, ReviewBusy.Saving, ReviewBusy.Discarding -> Unit
                null -> end(ReviewMemoryEnd.NotSaved)
            }
            state !is ReviewMemoryUiState.Reviewing || preview.id != state.previewId -> show(preview)
        }
    }

    /** A new preview (the first, Try again's new version, or one Memory Books put in its place) replaces the form. */
    private fun show(preview: MemoryPreview) {
        retryLimit?.cancel()
        repository.claimReview(preview.id)
        _uiState.value = ReviewMemoryUiState.Reviewing(
            previewId = preview.id,
            title = preview.title,
            content = preview.content,
            keywords = KeywordDraft(keywords = preview.keywords),
            titleLocked = preview.titleLocked,
            scene = preview.scene
        )
    }

    /** Ends a Try again that never brings a new version: the page can't tell for tracker previews. */
    private fun startRetryLimit() {
        retryLimit?.cancel()
        retryLimit = viewModelScope.launch {
            delay(RETRY_LIMIT)
            if (busy() == ReviewBusy.TryingAgain) end(ReviewMemoryEnd.NoNewVersion)
        }
    }

    /** Leaves the screen once. A Back after that (the first close didn't happen) still leaves. */
    private fun end(how: ReviewMemoryEnd) {
        if (hasEnded) {
            _ended.trySend(ReviewMemoryEnd.Done)
            return
        }
        hasEnded = true
        retryLimit?.cancel()
        _uiState.value = ReviewMemoryUiState.Waiting
        _ended.trySend(how)
    }

    private fun reviewing(): ReviewMemoryUiState.Reviewing? = _uiState.value as? ReviewMemoryUiState.Reviewing

    private fun busy(): ReviewBusy? = reviewing()?.busy

    private fun edit(change: (ReviewMemoryUiState.Reviewing) -> ReviewMemoryUiState.Reviewing) =
        _uiState.update { if (it is ReviewMemoryUiState.Reviewing && it.busy == null) change(it) else it }

    internal companion object {
        /** How long a Try again waits for a new version when Memory Books can't say it gave up. */
        val RETRY_LIMIT = 5.minutes
    }
}
