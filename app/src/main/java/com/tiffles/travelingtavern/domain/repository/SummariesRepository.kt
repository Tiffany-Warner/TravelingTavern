package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRequest
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySources
import kotlinx.coroutines.flow.StateFlow

/** Making a summary (an Arc, a Chapter …) in Memory Books, which does all the asking, saving and numbering. */
interface SummariesRepository {

    /**
     * The summary started last and what became of it, for as long as nothing else shows it: null once
     * its job, its review or a pop-up of its own is there to see, and after [dismissRun]. Unknown can
     * still turn into how it really ended.
     */
    val run: StateFlow<SummaryRun?>

    /** Forgets a [run] that is over or can't be told. One still running stays. */
    fun dismissRun()

    /**
     * What summaries of character [characterId]'s chat [chatFile] can be made from, read fresh; opens
     * and changes nothing. [MemoryBooksFailure.NotOpen]: that chat isn't the page's open chat.
     */
    suspend fun sources(characterId: String, chatFile: String): Result<SummarySources>

    /**
     * Starts [request] in Memory Books. It uses the model Memory Books is set up with, so only from a
     * user tap, and it is never sent again by itself. Success: started, or it can't be told ([run]
     * then says Unknown). A failure means nothing was started: [MemoryBooksFailure.Changed] when the
     * page no longer offers what the request holds, [MemoryBooksFailure.Busy] while SillyTavern or
     * Memory Books is in the middle of something, else NotOpen or Failed.
     */
    suspend fun make(request: SummaryRequest): Result<Unit>
}
