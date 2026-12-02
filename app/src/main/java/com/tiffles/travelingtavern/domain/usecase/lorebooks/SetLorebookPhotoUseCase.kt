package com.tiffles.travelingtavern.domain.usecase.lorebooks

import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import javax.inject.Inject

/** Sets the [PhotoCrop] part of a photo from the phone (a content URI) as a lorebook's cover. */
class SetLorebookPhotoUseCase @Inject constructor(private val repository: LorebookRepository) {
    suspend operator fun invoke(lorebook: String, uri: String, crop: PhotoCrop): Result<Unit> =
        repository.setPhoto(lorebook, uri, crop)
}
