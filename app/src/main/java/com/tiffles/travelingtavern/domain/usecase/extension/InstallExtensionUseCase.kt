package com.tiffles.travelingtavern.domain.usecase.extension

import com.tiffles.travelingtavern.domain.model.session.ExtensionOutcome
import com.tiffles.travelingtavern.domain.repository.ExtensionRepository
import javax.inject.Inject

/** Installs the desktop extension. Runs only from a tap; never retried. */
class InstallExtensionUseCase @Inject constructor(private val repository: ExtensionRepository) {
    suspend operator fun invoke(): ExtensionOutcome = repository.install()
}
