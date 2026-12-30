package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.appearance.MessageTextSize
import kotlinx.coroutines.flow.StateFlow

/** How chats look on this phone, for all characters. Kept on the phone only. */
interface ChatDisplayRepository {
    /** The size in use; null until the saved one has been read. */
    val textSize: StateFlow<MessageTextSize?>

    /**
     * Saves [size], then uses it. A save that fails changes nothing. Goes on after the screen that asked is
     * gone; of several quick picks the last one wins.
     */
    fun chooseTextSize(size: MessageTextSize)

    /** The laughs and moods the AI adds to a voice note show in its text; null until the saved choice has been read. */
    val showsEmotions: StateFlow<Boolean?>

    /** Saves [isOn], then uses it, like [chooseTextSize]. */
    fun setShowsEmotions(isOn: Boolean)
}
