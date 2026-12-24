package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRequest
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySource
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySources
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** An in-memory [SummariesRepository]: tests set [sources] (null: the read fails) and [failure], a start's result. */
class FakeSummariesRepository : SummariesRepository {
    override val run = MutableStateFlow<SummaryRun?>(null)
    var sources: SummarySources? = summarySources()
    var reads = 0
    var failure: MemoryBooksFailure? = null
    val made = mutableListOf<SummaryRequest>()

    /** When set, a start waits for it to complete. */
    var gate: CompletableDeferred<Unit>? = null

    override fun dismissRun() {
        run.value = null
    }

    override suspend fun sources(characterId: String, chatFile: String): Result<SummarySources> {
        reads++
        return sources?.let { Result.success(it) } ?: Result.failure(MemoryBooksException(MemoryBooksFailure.Failed))
    }

    override suspend fun make(request: SummaryRequest): Result<Unit> {
        made += request
        gate?.await()
        return failure?.let { Result.failure(MemoryBooksException(it)) } ?: Result.success(Unit)
    }
}

/** A memory ([kind] null) or a summary to make one from. */
fun summarySource(uid: Int, kind: SummaryKind? = null, chatFile: String? = if (kind == null) "Mara - 1" else null) = SummarySource(
    uid = uid, kind = kind, title = MemoryTitle("[00$uid] - ", "Entry $uid", "", uid),
    firstMessage = uid.takeIf { kind == null }, lastMessage = uid.takeIf { kind == null }?.plus(9), chatFile = chatFile
)

fun summarySources(
    sources: List<SummarySource> = listOf(summarySource(1), summarySource(2)),
    minimum: Int = 1,
    otherChats: Boolean = false,
    review: Boolean = false,
    busy: Boolean = false,
    canMake: Boolean = true
) = SummarySources(
    canMake = canMake, book = "Harbor", manual = false, sources = sources, otherChats = otherChats,
    minimums = SummaryKind.entries.associateWith { minimum }, review = review, busy = busy
)
