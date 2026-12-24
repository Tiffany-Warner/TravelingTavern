package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportResult
import com.tiffles.travelingtavern.domain.repository.CharacterImportRepository
import kotlinx.coroutines.CompletableDeferred

/** [CharacterImportRepository] for tests: each import waits until [end] completes. */
class FakeCharacterImportRepository : CharacterImportRepository {
    val imported = mutableListOf<String>()
    var end = CompletableDeferred<CardImportResult>()

    override suspend fun importCard(uri: String): CardImportResult {
        imported += uri
        return end.await()
    }
}
