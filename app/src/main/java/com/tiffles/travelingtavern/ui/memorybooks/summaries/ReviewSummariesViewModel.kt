package com.tiffles.travelingtavern.ui.memorybooks.summaries

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.EditedSummary
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryCard
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreviewAnswer
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.ui.components.KeywordDraft
import com.tiffles.travelingtavern.ui.memorybooks.review.ReviewEnding
import com.tiffles.travelingtavern.ui.memorybooks.review.ReviewMemoryEnd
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

/**
 * One summary with the user's edits. [index] is Memory Books' own number for it. [keep] false: Write
 * again. [sources]: the titles of the memories it was made from.
 */
data class SummaryDraft(
    val index: Int,
    val title: String,
    val content: String,
    val keywords: KeywordDraft,
    val keep: Boolean,
    val sources: List<String>
) {
    val isComplete: Boolean get() = title.isNotBlank() && content.isNotBlank()
}

sealed interface ReviewSummariesUiState {
    /** Before the first preview is read (a moment), or after the screen has ended. */
    data object Waiting : ReviewSummariesUiState

    /**
     * Memory Books' round of summaries [previewId], of [kind] (null: not known), with the user's edits. [choices]: each card can be
     * kept or written again; false when only the whole round can be saved. [saved]: summaries earlier
     * rounds saved; [leftOver]: memories no summary took. [editing]: the card (by its
     * [SummaryDraft.index]) whose text is open full screen. [busy]: an answer is on its way.
     * [showDiscard]: Discard or Back asked first; [showTryAgain]: Try again did, since it drops edits.
     */
    data class Reviewing(
        val previewId: Long,
        val tier: String,
        val kind: SummaryKind?,
        val choices: Boolean,
        val saved: Int,
        val leftOver: Int,
        val cards: List<SummaryDraft>,
        val editing: Int? = null,
        val busy: Boolean = false,
        val showDiscard: Boolean = false,
        val showTryAgain: Boolean = false
    ) : ReviewSummariesUiState {
        /** Memory Books drops the whole review when any title or summary is empty, also one to write again. */
        val canSave: Boolean get() = !busy && cards.all { it.isComplete }

        /** Save makes Memory Books ask the model for another round. */
        val saveWritesAgain: Boolean get() = leftOver > 0 || cards.any { !it.keep }

        /** Save makes Memory Books ask the model for keywords: it does for each summary saved without any. */
        val saveAsksForKeywords: Boolean get() = cards.any { it.keep && it.keywords.committed.isEmpty() }
    }
}

/**
 * Review summaries: the user's edits of a round of summaries, handed back to Memory Books with one of
 * its own buttons. Save and Try again may make it ask the model, so nothing is ever sent without a
 * tap. A round that follows is a new preview, which opens this screen again from Chat.
 */
@HiltViewModel
class ReviewSummariesViewModel @Inject constructor(
    private val repository: MemoryBooksRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<ReviewSummariesUiState>(ReviewSummariesUiState.Waiting)
    val uiState: StateFlow<ReviewSummariesUiState> = _uiState.asStateFlow()

    /** The summaries as Memory Books wrote them, to tell whether the user edited any. */
    private var original: List<SummaryCard> = emptyList()

    private val ending = ReviewEnding()

    /** One-shot: leave the screen; Chat says why when nothing was saved. */
    val ended: Flow<ReviewMemoryEnd> = ending.ended

    private val _actionFailed = Channel<MemoryBooksFailure>(Channel.BUFFERED)

    /** One-shot: an answer didn't go through (and why); the screen keeps its edits. */
    val actionFailed: Flow<MemoryBooksFailure> = _actionFailed.receiveAsFlow()

    init {
        viewModelScope.launch { repository.preview.collect(::onPreview) }
    }

    fun onTitleChange(index: Int, title: String) = editCard(index) { it.copy(title = title) }

    fun onContentChange(index: Int, content: String) = editCard(index) { it.copy(content = content) }

    /** Keep (true) or Write again (false), when Memory Books offers the choice. */
    fun setKeep(index: Int, keep: Boolean) = edit { state ->
        if (state.choices) state.withCard(index) { it.copy(keep = keep) } else state
    }

    /** The keyword line's text after an edit (see [KeywordDraft.type]); returns the text that stays in it. */
    fun typeKeywords(index: Int, line: String, pasted: Boolean): String {
        editCard(index) { it.copy(keywords = it.keywords.type(line, pasted)) }
        return reviewing()?.cards?.firstOrNull { it.index == index }?.keywords?.line ?: line
    }

    fun commitKeywordLine(index: Int) = editCard(index) { it.copy(keywords = it.keywords.commitLine()) }

    fun removeKeyword(index: Int, keyword: String) = editCard(index) { it.copy(keywords = it.keywords.remove(keyword)) }

    fun editKeyword(index: Int, keyword: String) = editCard(index) { it.copy(keywords = it.keywords.edit(keyword)) }

    /** Opens card [index]'s text full screen. */
    fun openText(index: Int) = edit { it.copy(editing = index) }

    fun save() {
        val state = reviewing()?.takeIf { it.canSave } ?: return
        send(state, SummaryPreviewAnswer.Save(state.cards.map { EditedSummary(it.index, it.title, it.content, it.keywords.committed, it.keep) }))
    }

    /** Try again: asks first when it would drop edits. */
    fun tryAgain() {
        val state = reviewing()?.takeIf { !it.busy } ?: return
        if (isEdited(state)) _uiState.value = state.copy(showTryAgain = true) else confirmTryAgain()
    }

    /** The model writes the whole round again. */
    fun confirmTryAgain() {
        val state = reviewing()?.takeIf { !it.busy } ?: return
        send(state.copy(showTryAgain = false), SummaryPreviewAnswer.TryAgain)
    }

    /** Back or Discard: closes the full-screen text first, then asks before discarding. */
    fun back() {
        val state = reviewing()
        when {
            state == null -> end(ReviewMemoryEnd.Done)
            state.editing != null -> _uiState.value = state.copy(editing = null)
            !state.busy -> _uiState.value = state.copy(showDiscard = true)
        }
    }

    /** Cancel in either dialog. */
    fun keepReviewing() = _uiState.update {
        if (it is ReviewSummariesUiState.Reviewing) it.copy(showDiscard = false, showTryAgain = false) else it
    }

    /** The dialog's Discard: Memory Books' Cancel, so this round isn't saved. A preview already gone is just as discarded. */
    fun discard() {
        val state = reviewing()?.takeIf { !it.busy } ?: return
        send(state.copy(showDiscard = false), SummaryPreviewAnswer.Discard, whenGone = ReviewMemoryEnd.Done)
    }

    private fun send(
        state: ReviewSummariesUiState.Reviewing,
        answer: SummaryPreviewAnswer,
        whenGone: ReviewMemoryEnd = ReviewMemoryEnd.SummariesNotSaved
    ) {
        _uiState.value = state.copy(busy = true)
        viewModelScope.launch {
            val failure = repository.answerSummaries(state.previewId, answer).exceptionOrNull()
            val reason = (failure as? MemoryBooksException)?.failure ?: MemoryBooksFailure.Failed
            when {
                failure == null -> end(ReviewMemoryEnd.Done)
                reason == MemoryBooksFailure.Gone -> end(whenGone)
                else -> {
                    _uiState.update { if (it is ReviewSummariesUiState.Reviewing) it.copy(busy = false) else it }
                    _actionFailed.send(reason)
                    // What the page did while the answer was on its way was left aside until now.
                    onPreview(repository.preview.value)
                }
            }
        }
    }

    private fun onPreview(preview: PendingReview?) {
        // An answer on its way ends the screen itself; the round that follows it then opens from Chat.
        if (ending.hasEnded || reviewing()?.busy == true) return
        when {
            preview !is SummaryPreview -> end(ReviewMemoryEnd.SummariesNotSaved)
            preview.id != reviewing()?.previewId -> show(preview)
        }
    }

    /** A new preview (the first, or one Memory Books put in its place) replaces the form. */
    private fun show(preview: SummaryPreview) {
        repository.claimReview(preview.id)
        original = preview.cards
        _uiState.value = ReviewSummariesUiState.Reviewing(
            previewId = preview.id,
            tier = preview.tier,
            kind = preview.kind,
            choices = preview.choices,
            saved = preview.saved,
            leftOver = preview.leftOver,
            cards = preview.cards.map { SummaryDraft(it.index, it.title, it.content, KeywordDraft(keywords = it.keywords), it.keep, it.sources) }
        )
    }

    /** A title, text or keyword differs from what Memory Books wrote; Keep or Write again is a choice, not an edit. */
    private fun isEdited(state: ReviewSummariesUiState.Reviewing): Boolean = state.cards.zip(original).any { (card, read) ->
        card.title != read.title || card.content != read.content || card.keywords.committed != read.keywords
    }

    private fun end(how: ReviewMemoryEnd) {
        _uiState.value = ReviewSummariesUiState.Waiting
        ending.end(how)
    }

    private fun reviewing(): ReviewSummariesUiState.Reviewing? = _uiState.value as? ReviewSummariesUiState.Reviewing

    private fun edit(change: (ReviewSummariesUiState.Reviewing) -> ReviewSummariesUiState.Reviewing) =
        _uiState.update { if (it is ReviewSummariesUiState.Reviewing && !it.busy) change(it) else it }

    private fun editCard(index: Int, change: (SummaryDraft) -> SummaryDraft) = edit { it.withCard(index, change) }

    private fun ReviewSummariesUiState.Reviewing.withCard(index: Int, change: (SummaryDraft) -> SummaryDraft) =
        copy(cards = cards.map { if (it.index == index) change(it) else it })
}
