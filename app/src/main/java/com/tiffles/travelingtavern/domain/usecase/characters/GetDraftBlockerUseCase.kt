package com.tiffles.travelingtavern.domain.usecase.characters

import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

/** Why nothing can be drafted right now. */
enum class DraftBlocker { NotConnected, ReplyRunning, MemoryBooksWorking }

/**
 * What stands in the way of a draft, or null. SillyTavern has one stop signal and one reply length for
 * everything it writes, so a draft waits for a reply and for Memory Books. A connection it hasn't
 * reported yet stands in no way: the page checks again before it sends.
 */
class GetDraftBlockerUseCase @Inject constructor(
    private val connections: ApiConnectionRepository,
    private val memoryBooks: MemoryBooksRepository,
    private val summaries: SummariesRepository
) {
    operator fun invoke(): Flow<DraftBlocker?> =
        combine(connections.connection, connections.generating, memoryBooks.jobs, summaries.run) { connection, generating, jobs, summary ->
            when {
                connection?.connected == false -> DraftBlocker.NotConnected
                generating -> DraftBlocker.ReplyRunning
                jobs.any { it.state != MemoryJobState.Failed } || summary?.followed == true -> DraftBlocker.MemoryBooksWorking
                else -> null
            }
        }.distinctUntilChanged()
}
