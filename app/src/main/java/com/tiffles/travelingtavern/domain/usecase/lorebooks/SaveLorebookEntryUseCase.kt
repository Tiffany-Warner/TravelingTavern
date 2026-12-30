package com.tiffles.travelingtavern.domain.usecase.lorebooks

import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import javax.inject.Inject

/**
 * Saves an entry. Keywords are trimmed and blanks dropped; everything else is saved as
 * typed. [LorebookRepository.saveEntry] has more on `loaded`. Returns the entry's uid (new for a new entry; null if SillyTavern didn't say).
 */
class SaveLorebookEntryUseCase @Inject constructor(private val repository: LorebookRepository) {
    suspend operator fun invoke(lorebook: String, entry: LorebookEntry, loaded: LorebookEntry?): Result<Int?> =
        repository.saveEntry(lorebook, entry.copy(keywords = entry.keywords.map { it.trim() }.filter { it.isNotEmpty() }), loaded)
}
