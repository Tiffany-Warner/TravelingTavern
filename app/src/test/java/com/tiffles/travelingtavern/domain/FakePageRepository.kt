package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.PageRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [PageRepository] for tests. */
class FakePageRepository : PageRepository {
    override val pageState = MutableStateFlow<PageState>(PageState.Ready)
    override val pageReady = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    override val filesNotSaved = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val windowLeftOpen = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** When set, [reloadPage] suspends until it completes with whether the new page got ready. */
    var reloadGate: CompletableDeferred<Boolean>? = null
    var reloadPageCalls = 0
    var retryCalls = 0

    override fun retry() {
        retryCalls++
    }

    /** Like the real one: a page that got ready also emits [pageReady]. */
    override suspend fun reloadPage(): Boolean {
        reloadPageCalls++
        val ready = reloadGate?.await() ?: true
        if (ready) pageReady.emit(Unit)
        return ready
    }
}
