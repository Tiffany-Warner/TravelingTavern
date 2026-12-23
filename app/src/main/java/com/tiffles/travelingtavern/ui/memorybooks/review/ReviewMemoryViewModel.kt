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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What Review memory is waiting for after a tap. */
enum class ReviewBusy { Saving, Discarding }

/** How Review memory ended: [Done] says nothing; the others tell Chat why nothing was saved. */
enum class ReviewMemoryEnd {
    Done,

    /** The preview went away without the app's answer (SillyTavern reloaded, Memory Books closed it, the page parked). */
    NotSaved
}

sealed interface ReviewMemoryUiState {
    /** Before the first preview is read (a moment), or after the screen has ended. */
    data object Waiting : ReviewMemoryUiState

    /**
     * Memory Books' preview [previewId] with the user's edits. [titleLocked]: a tracker preview, whose
     * title is the tracker's name and can't change; [trackerName] is that name as the heading shows
     * it. [showDiscard]: Discard or Back asked first.
     */
    data class Reviewing(
        val previewId: Long,
        val title: String,
        val content: String,
        val keywords: KeywordDraft,
        val titleLocked: Boolean,
        val scene: MemoryScene,
        val trackerName: String? = null,
        val busy: ReviewBusy? = null,
        val showDiscard: Boolean = false
    ) : ReviewMemoryUiState {
        /** Memory Books refuses an empty title or memory. */
        val canSave: Boolean get() = busy == null && title.isNotBlank() && content.isNotBlank()
    }
}

/**
 * Review memory: the user's edits of Memory Books' open preview, handed back to Memory Books with
 * one of its own buttons (Save or Discard). Nothing is ever sent without a tap. There is no Try
 * again: Memory Books runs memories as jobs, and there its Retry Generation fails the job.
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

    init {
        viewModelScope.launch { repository.preview.collect { onPreview(it as? MemoryPreview) } }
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

    /** Discard or Back: asks first. */
    fun back() {
        val state = _uiState.value
        when {
            state !is ReviewMemoryUiState.Reviewing -> end(ReviewMemoryEnd.Done)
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
            // A Save or Discard on its way ends with its own answer, which tells a pressed button from a
            // preview that went away first.
            preview == null -> if ((state as? ReviewMemoryUiState.Reviewing)?.busy == null) end(ReviewMemoryEnd.NotSaved)
            state !is ReviewMemoryUiState.Reviewing || preview.id != state.previewId -> show(preview)
        }
    }

    /** A new preview (the first, or one Memory Books put in its place) replaces the form. */
    private fun show(preview: MemoryPreview) {
        repository.claimReview(preview.id)
        _uiState.value = ReviewMemoryUiState.Reviewing(
            previewId = preview.id,
            title = preview.title,
            content = preview.content,
            keywords = KeywordDraft(keywords = preview.keywords),
            titleLocked = preview.titleLocked,
            scene = preview.scene,
            trackerName = preview.trackerName
        )
    }

    /** Leaves the screen once. A Back after that (the first close didn't happen) still leaves. */
    private fun end(how: ReviewMemoryEnd) {
        if (hasEnded) {
            _ended.trySend(ReviewMemoryEnd.Done)
            return
        }
        hasEnded = true
        _uiState.value = ReviewMemoryUiState.Waiting
        _ended.trySend(how)
    }

    private fun reviewing(): ReviewMemoryUiState.Reviewing? = _uiState.value as? ReviewMemoryUiState.Reviewing

    private fun edit(change: (ReviewMemoryUiState.Reviewing) -> ReviewMemoryUiState.Reviewing) =
        _uiState.update { if (it is ReviewMemoryUiState.Reviewing && it.busy == null) change(it) else it }
}
