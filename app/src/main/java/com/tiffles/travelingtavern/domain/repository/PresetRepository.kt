package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.presets.PresetRename
import com.tiffles.travelingtavern.domain.model.presets.PresetSwitch
import com.tiffles.travelingtavern.domain.model.presets.Presets
import com.tiffles.travelingtavern.domain.model.presets.SavedRules
import com.tiffles.travelingtavern.domain.model.presets.UnsavedChanges
import kotlinx.coroutines.flow.Flow

/**
 * SillyTavern's Chat Completion presets. They live in SillyTavern; the app keeps none. Nothing here asks
 * the model for anything.
 */
interface PresetRepository {

    /** What SillyTavern has now, also after a change made elsewhere. Null until it first says so. */
    val presets: Flow<Presets?>

    val pageState: Flow<PageState>

    /** Loads the page again after an error. */
    fun retry()

    /** Asks SillyTavern for [presets], once its page is ready. False when it then didn't answer in time. */
    suspend fun refresh(): Boolean

    /**
     * Uses preset [name] in every chat, without ever changing the API, the model, an address or a key.
     * [changes] null: asks first ([PresetSwitch.HasUnsavedChanges]) when unsaved settings would be lost.
     */
    suspend fun use(name: String, changes: UnsavedChanges? = null): PresetSwitch

    /** Gives preset [name] a [newName]. Everything else about it stays, and it is never lost on the way. */
    suspend fun rename(name: String, newName: String): PresetRename

    /** What preset [name]'s text rules do. Whether they are on is in [presets]. */
    suspend fun rules(name: String): SavedRules

    /** Turns preset [name]'s text rules on or off and draws the open chat anew. Its file stays as it is. False when nothing changed. */
    suspend fun setRules(name: String, on: Boolean): Boolean
}
