package com.tiffles.travelingtavern.domain.usecase.lorebooks

import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import javax.inject.Inject

/** Sets a lorebook's cover picture, or removes it with null. */
class SetLorebookPictureUseCase @Inject constructor(private val repository: LorebookRepository) {
    suspend operator fun invoke(lorebook: String, picture: LorebookPicture?): Result<Unit> =
        repository.setPicture(lorebook, picture)
}
