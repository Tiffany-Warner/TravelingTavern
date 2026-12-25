package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.appearance.Appearance
import kotlinx.coroutines.flow.StateFlow

/** The app's light or dark choice, kept on this phone only. */
interface AppearanceRepository {
    /** The choice in use; null until the saved one has been read. */
    val appearance: StateFlow<Appearance?>

    /**
     * Saves [appearance], then applies it to the whole app. A save that fails changes nothing. Goes on
     * after the screen that asked is gone; of several quick picks the last one wins.
     */
    fun choose(appearance: Appearance)
}
