package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookAdd
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFileResult
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookImportFailure
import com.tiffles.travelingtavern.domain.repository.LorebookImportRepository
import kotlinx.coroutines.CompletableDeferred

class FakeLorebookImportRepository : LorebookImportRepository {
    var read: LorebookFileResult = LorebookFileResult.Failed(LorebookImportFailure.Unreadable)
    var result: LorebookAdd? = null

    /** When set, reading or adding waits for it. */
    var gate: CompletableDeferred<Unit>? = null
    val reads = mutableListOf<String>()
    val added = mutableListOf<String>()

    override suspend fun read(uri: String): LorebookFileResult {
        reads += uri
        gate?.await()
        return read
    }

    override suspend fun add(file: LorebookFile, name: String): LorebookAdd {
        added += name
        gate?.await()
        return result ?: LorebookAdd.Added(name)
    }
}
