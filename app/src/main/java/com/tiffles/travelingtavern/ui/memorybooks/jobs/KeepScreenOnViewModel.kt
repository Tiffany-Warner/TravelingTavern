package com.tiffles.travelingtavern.ui.memorybooks.jobs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Whether the screen should stay on: while Memory Books makes a memory or a summary, since Android
 * can cut the model's answer off once the screen is off. Not for one waiting its turn or for its
 * review, nor for a summary without a job while a pop-up waits for the user. Each counts for [LIMIT] at most, so one that is stuck doesn't
 * keep the screen on.
 */
@HiltViewModel
class KeepScreenOnViewModel @Inject constructor(memoryBooks: MemoryBooksRepository, summaries: SummariesRepository) : ViewModel() {

    /** What is being made now: the jobs' ids, and [RUN] for a summary with no job to show it. */
    private val making = combine(memoryBooks.jobs, summaries.run, memoryBooks.popupWaiting) { jobs, run, waiting ->
        val ids = jobs.filter { it.state == MemoryJobState.Making && it.isMemoryOrSummary }.map { it.id }.toSet()
        if (run?.state == SummaryRunState.Running && !waiting) ids + RUN else ids
    }.distinctUntilChanged()

    /** Those of them that have had their [LIMIT]. */
    private val expired = MutableStateFlow<Set<String>>(emptySet())
    private val timers = mutableMapOf<String, Job>()

    val keepOn: StateFlow<Boolean> = combine(making, expired) { now, over -> (now - over).isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        viewModelScope.launch { making.collect(::follow) }
    }

    private fun follow(now: Set<String>) {
        (timers.keys - now).forEach { timers.remove(it)?.cancel() }
        expired.update { it intersect now }
        (now - timers.keys).forEach { id ->
            timers[id] = viewModelScope.launch {
                delay(LIMIT)
                expired.update { it + id }
            }
        }
    }

    internal companion object {
        private const val RUN = "run"
        val LIMIT = 30.minutes
    }
}
