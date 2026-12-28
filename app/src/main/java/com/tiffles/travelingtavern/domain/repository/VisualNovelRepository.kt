package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import kotlinx.coroutines.flow.StateFlow

/** Visual novel mode on this phone, for all characters. Kept on the phone only: SillyTavern is never told of it. */
interface VisualNovelRepository {
    /** What is in use; null until the saved settings have been read. */
    val settings: StateFlow<VisualNovelSettings?>

    /**
     * Turns the mode on or off: saves, then uses it, like each change here. A save that fails changes nothing. Goes on after the
     * screen that asked is gone; of several quick changes each one counts.
     */
    fun turn(on: Boolean)

    /** On when it is off, and off when it is on. */
    fun toggle()

    fun chooseMessages(look: MessageLook)

    fun chooseRoom(room: TextRoom)

    /** Whether the sheet that explains the mode was shown on this phone; null when that can't be read. */
    suspend fun isIntroSeen(): Boolean?

    /** Remembers that the sheet was shown; false when that couldn't be saved. */
    suspend fun saveIntroSeen(): Boolean
}
