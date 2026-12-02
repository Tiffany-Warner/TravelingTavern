package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.session.ExtensionOutcome

/** Installs, updates (A8) and uninstalls (1.8b S9) the desktop extension in SillyTavern through the page. */
interface ExtensionRepository {

    /** Installs it for this SillyTavern user from its default branch; reloads the page on success. */
    suspend fun install(): ExtensionOutcome

    /** Pulls its current branch; reloads the page when something was pulled. */
    suspend fun update(): ExtensionOutcome

    /**
     * Deletes it from this SillyTavern user's extensions folder with SillyTavern's own endpoint. On
     * success, marks the one-time prompt shown and reloads the page with a cleared cache.
     */
    suspend fun uninstall(): ExtensionOutcome
}
