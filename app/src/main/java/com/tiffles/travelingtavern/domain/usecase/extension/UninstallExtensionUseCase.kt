package com.tiffles.travelingtavern.domain.usecase.extension

import com.tiffles.travelingtavern.domain.model.session.ExtensionOutcome
import com.tiffles.travelingtavern.domain.repository.ExtensionRepository
import javax.inject.Inject

/** Uninstalls the desktop extension for this SillyTavern user (1.8b S9). Runs only from a confirmed tap; never retried. */
class UninstallExtensionUseCase @Inject constructor(private val repository: ExtensionRepository) {
    suspend operator fun invoke(): ExtensionOutcome = repository.uninstall()
}
