package com.tiffles.travelingtavern.domain.usecase.lorebooks

import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import javax.inject.Inject

/** A lorebook's entries, read fresh from the server, in SillyTavern's display order. */
class GetLorebookEntriesUseCase @Inject constructor(private val repository: LorebookRepository) {
    suspend operator fun invoke(name: String): Result<List<LorebookEntry>> = repository.entries(name)
}
