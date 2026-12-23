package com.tiffles.travelingtavern.ui.memorybooks.review

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** How a review of Memory Books' preview ended: [Done] says nothing; the others tell Chat why nothing was saved. */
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

    /** One-shot: leave the screen; Chat says why when nothing was saved. */
    val ended: Flow<ReviewMemoryEnd> = _ended.receiveAsFlow()

    var hasEnded = false
        private set

    /** Leaves the screen once. A Back after that (the first close didn't happen) still leaves. */
    fun end(how: ReviewMemoryEnd) {
        _ended.trySend(if (hasEnded) ReviewMemoryEnd.Done else how)
        hasEnded = true
    }
}
