package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.memorybooks.DisplaySwitch
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import kotlinx.coroutines.flow.Flow

/**
 * Memory Books' chat display settings, and showing a change to them in the open chat. What a change needs goes
 * on after the screen that asked is gone.
 */
interface MemoryBooksDisplayRepository {

    /** The switch whose change shows once the running reply finishes, or null. */
    val waiting: Flow<DisplaySwitch?>

    /** The settings as saved in SillyTavern, after a [set] that still runs. */
    suspend fun read(): Result<MemoryBooksDisplay>

    /**
     * Saves [before] with [switch] turned [on] or off; the result is what is saved now. Memory Books draws its
     * line and button again only when a chat opens, so after a change to either the open chat is re-opened,
     * once for several quick changes and never during a reply.
     */
    suspend fun set(before: MemoryBooksDisplay, switch: DisplaySwitch, on: Boolean): Result<MemoryBooksDisplay>
}
