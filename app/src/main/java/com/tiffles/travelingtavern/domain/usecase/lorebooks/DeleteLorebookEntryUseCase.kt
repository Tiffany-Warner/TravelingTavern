package com.tiffles.travelingtavern.domain.usecase.lorebooks

import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import javax.inject.Inject

class DeleteLorebookEntryUseCase @Inject constructor(private val repository: LorebookRepository) {
    suspend operator fun invoke(lorebook: String, uid: Int, loaded: LorebookEntry?): Result<Unit> = repository.deleteEntry(lorebook, uid, loaded)
}
