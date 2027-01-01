package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.webview.Watchdog
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.PageRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** [PageRepository] on the shared WebView and the bridge's `ready` messages. */
@Singleton
class PageRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val holder: WebViewHolder
) : PageRepository {

    override val pageState: Flow<PageState> = holder.pageState

    override val pageReady: Flow<Unit> = bridge.messages.filter { it is BridgeMessage.Ready }.map { }

    override val filesNotSaved: Flow<Unit> = holder.filesNotSaved

    override val windowLeftOpen: Flow<Unit> = bridge.messages.filter { it is BridgeMessage.WindowLeftOpen }.map { }

    /**
     * Listens for the new page's ready before reloading, so a ready from the page being replaced
     * (the bridge's ready flag stays true until the reload starts) is never taken for it.
     */
    override suspend fun reloadPage(): Boolean {
        val ready = withTimeoutOrNull(PAGE_READY_TIMEOUT) {
            bridge.messages.onSubscription { holder.retry() }.first { it is BridgeMessage.Ready }
        }
        if (ready == null) Log.w(TAG, "Page not ready within $PAGE_READY_TIMEOUT after a reload")
        return ready != null
    }

    override fun retry() = holder.retry()

    internal companion object {
        private const val TAG = "PageRepository"
        val PAGE_READY_TIMEOUT = Watchdog.LOAD_TIMEOUT
    }
}
