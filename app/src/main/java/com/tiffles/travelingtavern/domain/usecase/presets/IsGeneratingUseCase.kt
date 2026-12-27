package com.tiffles.travelingtavern.domain.usecase.presets

import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

/** Whether SillyTavern is writing something: a reply, or a memory or summary of Memory Books. */
class IsGeneratingUseCase @Inject constructor(
    private val connections: ApiConnectionRepository,
    private val memoryBooks: MemoryBooksRepository,
    private val summaries: SummariesRepository
) {
    operator fun invoke(): Flow<Boolean> =
        combine(connections.generating, memoryBooks.jobs, summaries.run) { generating, jobs, summary ->
            generating || jobs.any { it.state != MemoryJobState.Failed } || summary?.followed == true
        }.distinctUntilChanged()
}
