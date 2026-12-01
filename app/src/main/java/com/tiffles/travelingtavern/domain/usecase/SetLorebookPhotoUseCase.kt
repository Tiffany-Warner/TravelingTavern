package com.tiffles.travelingtavern.domain.usecase

import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import javax.inject.Inject

/** Sets a photo from the phone (a content URI from the photo picker) as a lorebook's cover. */
class SetLorebookPhotoUseCase @Inject constructor(private val repository: LorebookRepository) {
    suspend operator fun invoke(lorebook: String, uri: String): Result<Unit> =
        repository.setPhoto(lorebook, uri)
}
