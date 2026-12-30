package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.repository.LastingSaves
import kotlinx.coroutines.flow.MutableSharedFlow

/** Runs each save in the caller, and counts them. */
class FakeLastingSaves : LastingSaves {
    override val failedLater = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    var saves = 0

    override suspend fun <T> run(isWhole: (T) -> Boolean, save: suspend () -> Result<T>): Result<T> {
        saves++
        return save()
    }
}
