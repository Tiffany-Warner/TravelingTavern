package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.repository.LastingSaves
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Runs the saves on the app's scope; the caller only waits. */
@Singleton
class LastingSavesImpl @Inject constructor(@param:ApplicationScope private val scope: CoroutineScope) : LastingSaves {

    private val _failedLater = Channel<Unit>(Channel.BUFFERED)
    override val failedLater: Flow<Unit> = _failedLater.receiveAsFlow()

    override suspend fun <T> run(isWhole: (T) -> Boolean, save: suspend () -> Result<T>): Result<T> {
        val saving = scope.async { save() }
        try {
            return saving.await()
        } catch (e: CancellationException) {
            scope.launch { if (!saving.await().fold(isWhole) { false }) _failedLater.send(Unit) }
            throw e
        }
    }
}
