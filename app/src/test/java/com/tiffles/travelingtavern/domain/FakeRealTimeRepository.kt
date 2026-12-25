package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.model.characters.RealTime
import com.tiffles.travelingtavern.domain.model.characters.RealTimeChange
import com.tiffles.travelingtavern.domain.repository.RealTimeRepository
import kotlinx.coroutines.CompletableDeferred

/** A [RealTimeRepository] that records its changes and answers with [saved] and [result], once the gates (if set) complete. */
class FakeRealTimeRepository : RealTimeRepository {
    var saved: Result<RealTime> = Result.success(RealTime())
    var readGate: CompletableDeferred<Unit>? = null
    val reads = mutableListOf<String>()

    var result = RealTimeChange.Saved
    var saveGate: CompletableDeferred<Unit>? = null
    val changes = mutableListOf<String>()

    override suspend fun read(characterId: String): Result<RealTime> {
        reads += characterId
        readGate?.await()
        return saved
    }

    /** What the page has, for the clock line; [saved] when null. */
    var inPage: Result<RealTime>? = null
    var pageReads = 0

    override suspend fun current(characterId: String): Result<RealTime> {
        pageReads++
        return inPage ?: saved
    }

    override suspend fun setHome(characterId: String, city: City?): RealTimeChange = change("$characterId home=${city?.zone}/${city?.name}")

    override suspend fun setOn(characterId: String, on: Boolean): RealTimeChange = change("$characterId on=$on")

    override suspend fun setNoticesAway(characterId: String, on: Boolean): RealTimeChange = change("$characterId away=$on")

    private suspend fun change(change: String): RealTimeChange {
        changes += change
        saveGate?.await()
        return result
    }
}
