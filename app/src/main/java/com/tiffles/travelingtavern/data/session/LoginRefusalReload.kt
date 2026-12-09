package com.tiffles.travelingtavern.data.session

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.PageState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A lease read the server refused (`401`: the saved login was rejected, e.g. the password changed
 * on the server while the app was open; `403`: SillyTavern's sign-in session is gone, with user
 * accounts on) means SillyTavern can't run in the page any more, not that it can't be reached.
 * Instead of the "Can't reach SillyTavern" scrim, the page reloads once: the reload ends on the
 * app's own login error (with Server settings) or SillyTavern's sign-in page.
 *
 * At most one reload per load the app starts (start, Retry, a settings save): a server that
 * refuses the lease file but still serves the page can't cause a reload loop, and then parks as
 * unreadable, as before. Only while the page is [PageState.Ready]: a page that already failed
 * shows its own error.
 *
 * Covers the app's pre-check ([LeaseGate], through [onRefused]) and the page's own lease read:
 * when the page reports `unreadable` while ready, one read tells whether it was refused. Call
 * [start] once, from `Application.onCreate`. Main thread. Logs carry the status and outcome only.
 */
@Singleton
class LoginRefusalReload internal constructor(
    private val appLoads: () -> Int,
    private val pageReady: () -> Boolean,
    private val reload: () -> Unit,
    private val leaseStates: Flow<BridgeMessage.LeaseState?>,
    private val reader: LeaseFileReader,
    private val scope: CoroutineScope
) {

    @Inject
    constructor(
        holder: WebViewHolder,
        store: LeaseStateStore,
        reader: LeaseFileReader,
        @ApplicationScope scope: CoroutineScope
    ) : this(
        appLoads = { holder.appLoadCount },
        pageReady = { holder.pageState.value == PageState.Ready },
        reload = holder::reload,
        leaseStates = store.lastState,
        reader = reader,
        scope = scope
    )

    private var reloadedForLoad: Int? = null

    fun start() {
        scope.launch {
            leaseStates.filter { it?.reason == UNREADABLE && pageReady() }.collect { state ->
                val read = reader.read(requireNotNull(state).origin)
                if (read is LeaseFileRead.Refused) onRefused(read.status)
            }
        }
    }

    /** A lease read answered [status] (401 or 403). True when the page is reloading for it. */
    fun onRefused(status: Int): Boolean {
        val load = appLoads()
        if (!pageReady() || reloadedForLoad == load) {
            Log.i(TAG, "Lease read refused ($status): no reload")
            return false
        }
        reloadedForLoad = load
        Log.i(TAG, "Lease read refused ($status): reloading once")
        reload()
        return true
    }

    private companion object {
        const val TAG = "LoginRefusalReload"
        const val UNREADABLE = "unreadable"
    }
}
