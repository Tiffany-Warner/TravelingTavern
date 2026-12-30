package com.tiffles.travelingtavern.domain.repository

import kotlinx.coroutines.flow.Flow

/** Lets an editor's save go on to its end when the user leaves the screen meanwhile. */
interface LastingSaves {
    /** One-shot: a save failed whose screen was gone by then. */
    val failedLater: Flow<Unit>

    /** The result of [save], which also ends when the caller is cancelled before that. */
    suspend fun <T> run(save: suspend () -> Result<T>): Result<T>
}
