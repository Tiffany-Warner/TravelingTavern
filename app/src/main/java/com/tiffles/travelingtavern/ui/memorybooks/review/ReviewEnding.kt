package com.tiffles.travelingtavern.ui.memorybooks.review

import androidx.annotation.StringRes
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** How a review of Memory Books' preview ended: [Done] says nothing; the others tell the screen under the review why nothing was saved. */
enum class ReviewMemoryEnd {
    Done,

    /** The memory's preview went away without the app's answer (SillyTavern reloaded, Memory Books closed it, the page parked). */
    NotSaved,

    /** The same for a round of summaries. */
    SummariesNotSaved
}

/** A review screen's end, told once however many ways it comes. */
internal class ReviewEnding {
    private val _ended = Channel<ReviewMemoryEnd>(Channel.BUFFERED)

    /** One-shot: leave the screen; the one under it says why when nothing was saved. */
    val ended: Flow<ReviewMemoryEnd> = _ended.receiveAsFlow()

    var hasEnded = false
        private set

    /** Leaves the screen once. A Back after that (the first close didn't happen) still leaves. */
    fun end(how: ReviewMemoryEnd) {
        _ended.trySend(if (hasEnded) ReviewMemoryEnd.Done else how)
        hasEnded = true
    }
}

/** What a review screen says when an answer didn't go through. */
@StringRes
internal fun reviewFailureText(reason: MemoryBooksFailure): Int = when (reason) {
    MemoryBooksFailure.Changed -> R.string.memory_review_changed
    MemoryBooksFailure.ChatLoading -> R.string.chat_loading_try_again
    else -> R.string.memory_review_failed
}
