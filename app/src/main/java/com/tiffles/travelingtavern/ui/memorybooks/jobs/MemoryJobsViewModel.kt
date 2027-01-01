package com.tiffles.travelingtavern.ui.memorybooks.jobs

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJob
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreview
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One row of the Memory jobs sheet. */
sealed interface MemoryJobRow {
    /** A job of the page's open chat, from Memory Books' drawer. */
    data class Job(val job: MemoryJob) : MemoryJobRow

    /** A memory, or a round of [summaryTier] summaries ("Arc"), waiting for review on [chat] (Memory Books' preview [previewId]). */
    data class Review(val previewId: Long, val chat: MemoryChat, val summaryTier: String? = null) : MemoryJobRow
}

/**
 * "Making a memory" in Chat for job [jobId], messages [firstMessage]–[lastMessage], or the same for
 * a [summary]. [isHere]: for the chat Chat shows; else for [characterName]'s chat ("" when unknown: "another chat").
 */
data class MemoryJobNotice(
    val jobId: String,
    val isHere: Boolean,
    val characterName: String,
    val firstMessage: Int?,
    val lastMessage: Int?,
    val summary: SummaryKind? = null
)

/**
 * The memory jobs icon, its sheet and Chat's notice. [rows]: making, ready to review, waiting,
 * failed. [count] is the icon's number; [failedOnly]: every row is a failed job (the icon then
 * shows in the error color). [confirmCancel]: the job whose Cancel waits for its confirmation.
 * [memoryBooksOn]: Memory Books is installed and on, so Chat offers its menu items. [retrying]:
 * failed jobs whose Retry is on its way (their Retry is off).
 */
data class MemoryJobsUiState(
    val memoryBooksOn: Boolean = false,
    val rows: List<MemoryJobRow> = emptyList(),
    val notice: MemoryJobNotice? = null,
    val sheetOpen: Boolean = false,
    val confirmCancel: String? = null,
    val actionFailed: Boolean = false,
    /** It failed because the chat is still being read. */
    val isChatLoading: Boolean = false,
    val retrying: Set<String> = emptySet()
) {
    val count: Int get() = rows.size
    val failedOnly: Boolean get() = rows.isNotEmpty() && rows.all { it is MemoryJobRow.Job && it.job.state == MemoryJobState.Failed }
}

/**
 * Memory Books' jobs for Chat's and the Chats tab's top bars. Memory Books lists only the page's
 * open chat's jobs; a memory or summaries waiting for review in any chat are added from the open preview. Cancel
 * asks first; Retry makes the memory again, so it only ever follows a tap.
 */
@HiltViewModel
class MemoryJobsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val memoryBooks: MemoryBooksRepository
) : ViewModel() {

    /** Chat's character; null on the Chats tab, which shows no notice. */
    private val characterId: String? = savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID]
    private val local = MutableStateFlow(MemoryJobsUiState())

    val uiState: StateFlow<MemoryJobsUiState> =
        combine(memoryBooks.jobs, memoryBooks.preview, memoryBooks.dismissedJobNotices, memoryBooks.available, local) { jobs, preview, dismissed, on, state ->
            // A Cancel waiting for its confirmation is dropped once its job has finished.
            val confirm = state.confirmCancel?.takeIf { id -> jobs.any { it.id == id && it.state != MemoryJobState.Failed } }
            state.copy(memoryBooksOn = on, rows = rows(jobs, preview), notice = notice(jobs, dismissed), confirmCancel = confirm)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), MemoryJobsUiState())

    init {
        // A retry counts as on its way until Memory Books' row has moved on (left Failed or gone; it
        // redraws once a second). Seen once is enough: a retry that fails again can be retried.
        viewModelScope.launch {
            memoryBooks.jobs.collect { jobs ->
                local.update { state ->
                    state.copy(retrying = state.retrying.filterTo(mutableSetOf()) { id -> jobs.any { it.id == id && it.state == MemoryJobState.Failed } })
                }
            }
        }
    }

    fun openSheet() = local.update { it.copy(sheetOpen = true, actionFailed = false) }

    fun dismissSheet() = local.update { it.copy(sheetOpen = false, confirmCancel = null, actionFailed = false) }

    fun dismissNotice(jobId: String) = memoryBooks.dismissJobNotice(jobId)

    fun requestCancel(jobId: String) = local.update { it.copy(confirmCancel = jobId, actionFailed = false) }

    fun cancelConfirm() = local.update { it.copy(confirmCancel = null) }

    /** Stops the job waiting for its confirmation. A job that finished meanwhile needs nothing. */
    fun confirmCancel() {
        // The shown state: it has dropped a Cancel whose job finished meanwhile.
        val jobId = uiState.value.confirmCancel
        local.update { it.copy(confirmCancel = null) }
        if (jobId == null) return
        viewModelScope.launch { report(memoryBooks.cancelJob(jobId)) }
    }

    /** Memory Books' Retry for failed job [jobId]: the user's tap makes the memory again. */
    fun retry(jobId: String) {
        if (jobId in uiState.value.retrying) return
        local.update { it.copy(actionFailed = false, retrying = it.retrying + jobId) }
        viewModelScope.launch {
            val result = memoryBooks.retryJob(jobId)
            report(result)
            // A row that never moves on doesn't keep Retry off for good.
            if (result.isSuccess) delay(RETRY_SETTLE)
            local.update { it.copy(retrying = it.retrying - jobId) }
        }
    }

    /** Failed job [jobId] isn't shown any more. Nothing is made or deleted. */
    fun dismissFailed(jobId: String) = memoryBooks.dismissFailedJob(jobId)

    /**
     * Open chat on a Ready to review row: the review opens there even if it was left once before.
     * Returns the chat to open, or null when that review isn't waiting any more.
     */
    fun openReview(previewId: Long): MemoryChat? {
        val preview = memoryBooks.preview.value?.takeIf { it.id == previewId } ?: return null
        memoryBooks.requestReview(preview.id)
        local.update { it.copy(sheetOpen = false) }
        return preview.chat
    }

    private fun report(result: Result<Unit>) {
        val failure = (result.exceptionOrNull() as? MemoryBooksException)?.failure
        if (result.isFailure && failure != MemoryBooksFailure.Gone) {
            local.update { it.copy(actionFailed = true, isChatLoading = failure == MemoryBooksFailure.ChatLoading) }
        }
    }

    private fun rows(jobs: List<MemoryJob>, preview: PendingReview?): List<MemoryJobRow> {
        val byState = jobs.groupBy { it.state }
        fun of(state: MemoryJobState) = byState[state].orEmpty().map { MemoryJobRow.Job(it) }
        return of(MemoryJobState.Making) +
            listOfNotNull(preview?.let { MemoryJobRow.Review(it.id, it.chat, summaryTier = (it as? SummaryPreview)?.tier) }) +
            of(MemoryJobState.Waiting) +
            of(MemoryJobState.Failed)
    }

    /** The first memory or summary being made or waiting whose notice is still open; only in Chat. */
    private fun notice(jobs: List<MemoryJob>, dismissed: Set<String>): MemoryJobNotice? {
        if (characterId == null) return null
        val job = jobs.firstOrNull {
            it.isMemoryOrSummary && it.state != MemoryJobState.Failed && it.id !in dismissed
        } ?: return null
        return MemoryJobNotice(
            jobId = job.id,
            isHere = job.chat.characterId == characterId,
            characterName = job.chat.characterName,
            firstMessage = job.firstMessage,
            lastMessage = job.lastMessage,
            summary = job.summary
        )
    }

    private companion object {
        /** Keeps the state through a rotation. */
        val STOP_TIMEOUT = 5.seconds

        /** How long a sent Retry keeps its button off if Memory Books' row never moves on. */
        val RETRY_SETTLE = 5.seconds
    }
}
