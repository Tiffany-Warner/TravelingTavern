package com.tiffles.travelingtavern.ui.memorybooks.jobs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Whether the screen should stay on: while Memory Books makes a memory or a summary, since Android
 * can cut the model's answer off once the screen is off. Not for one waiting its turn or for its
 * review. A job counts for [LIMIT] at most, so one that is stuck doesn't keep the screen on. A summary
 * without a job counts for as long as the app follows it, which has a limit of its own, but not while
 * a pop-up waits for the user.
 */
@HiltViewModel
class KeepScreenOnViewModel @Inject constructor(memoryBooks: MemoryBooksRepository, summaries: SummariesRepository) : ViewModel() {

    /** The ids of the jobs being made now. */
    private val making = memoryBooks.jobs
        .map { jobs -> jobs.filter { it.state == MemoryJobState.Making && it.isMemoryOrSummary }.map { it.id }.toSet() }
        .distinctUntilChanged()

    /** A summary is being made with no job to show it. */
    private val following = combine(summaries.run, memoryBooks.popupWaiting) { run, waiting -> run?.followed == true && !waiting }

    /** The jobs being made that have had their [LIMIT]. */
    private val expired = MutableStateFlow<Set<String>>(emptySet())
    private val timers = mutableMapOf<String, Job>()

    val keepOn: StateFlow<Boolean> = combine(making, expired, following) { now, over, run -> run || (now - over).isNotEmpty() }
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
        val LIMIT = 30.minutes
    }
}
