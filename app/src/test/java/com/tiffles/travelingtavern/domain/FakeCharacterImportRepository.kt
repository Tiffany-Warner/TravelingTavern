package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportResult
import com.tiffles.travelingtavern.domain.repository.CharacterImportRepository
import kotlinx.coroutines.CompletableDeferred

/** [CharacterImportRepository] for tests: each import waits until [end] completes. */
class FakeCharacterImportRepository : CharacterImportRepository {
    val imported = mutableListOf<String>()
    var end = CompletableDeferred<CardImportResult>()

    /** Those that may replace expression pictures. */
    val replacing = mutableListOf<String>()

    override suspend fun importCard(uri: String, replaceExpressions: Boolean): CardImportResult {
        if (replaceExpressions) replacing += uri
        imported += uri
        return end.await()
    }
}
