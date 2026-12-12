package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.BuildConfig
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseGate
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.session.isExtensionPromptDue
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.session.toProtection
import com.tiffles.travelingtavern.data.session.toProtectionStatus
import com.tiffles.travelingtavern.data.settings.ExtensionPromptFlag
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelBanner
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.domain.repository.LeaseRepository
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** [LeaseRepository] over [LeaseStateStore], the bridge and the WebView. */
@Singleton
class LeaseRepositoryImpl internal constructor(
    private val store: LeaseStateStore,
    private val client: BridgeClient,
    private val bridge: BridgeRepository,
    private val holder: WebViewHolder,
    gate: LeaseGate,
    private val promptFlag: ExtensionPromptFlag,
    private val scope: CoroutineScope,
    appLeaseVersion: Int
) : LeaseRepository {

    @Inject
    constructor(
        store: LeaseStateStore,
        client: BridgeClient,
        bridge: BridgeRepository,
        holder: WebViewHolder,
        gate: LeaseGate,
        promptFlag: ExtensionPromptFlag,
        @ApplicationScope scope: CoroutineScope
    ) : this(store, client, bridge, holder, gate, promptFlag, scope, BuildConfig.LEASE_VERSION)

    /** The store's status, without a parked scrim while the page itself failed (see [shownLeaseStatus]). */
    override val status: StateFlow<LeaseStatus> =
        combine(store.status, holder.pageState, ::shownLeaseStatus).stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = shownLeaseStatus(store.status.value, holder.pageState.value)
        )

    override val unprotected: StateFlow<Boolean> = store.unprotected

    init {
        watchClaiming()
    }

    /**
     * A healthy claim reports `claiming` for a second or two, and every step of the page's claim
     * has its own limit. Claiming for [CLAIMING_LIMIT] means the page may have stopped running:
     * the scrim then offers Refresh, which reloads from here even when the page doesn't answer.
     */
    private fun watchClaiming() {
        scope.launch {
            store.status
                .map { (it as? LeaseStatus.Parked)?.reason == ParkReason.Claiming }
                .distinctUntilChanged()
                .collectLatest { claiming ->
                    if (!claiming) return@collectLatest
                    delay(CLAIMING_LIMIT)
                    withContext(Dispatchers.Main) { store.onClaimingTooLong() }
                }
        }
    }

    override val commandWaiting: StateFlow<Boolean> = gate.waiting

    override val stillLoading: Flow<Unit> = gate.stillLoading

    override val replyInterrupted: StateFlow<Boolean> = store.replyInterrupted

    override fun onReplyInterruptedShown() = store.onReplyInterruptedShown()

    override val modelBanner: StateFlow<ModelBanner?> = store.modelBanner

    override val replyNotStarted: Flow<Unit> = store.replyNotStarted

    /**
     * Runs on the app scope and is joined, so leaving the Chat screen mid-Connect still ends it
     * (the banner's `connecting` would otherwise stay set).
     */
    override suspend fun connectModel() {
        scope.launch { connect() }.join()
    }

    private suspend fun connect() {
        val token = withContext(Dispatchers.Main) { store.onConnectStarted() } ?: return
        val requestId = UUID.randomUUID().toString()
        var sent = false
        val answer = withTimeoutOrNull(CONNECT_ANSWER) {
            bridge.messages.sendAndAwait({ client.connectModel(requestId).also { sent = it } }) {
                it is BridgeMessage.ConnectResult && it.requestId == requestId
            }
        } as? BridgeMessage.ConnectResult
        // No answer after it was sent counts as still not connected: the page's own wait is over.
        withContext(Dispatchers.Main) { store.onConnectFinished(token, tried = sent, connected = answer?.connected == true) }
    }

    override suspend fun useHere() = claim { client.useHere() }

    override suspend fun takeOverAnyway() {
        withContext(Dispatchers.Main) { store.onParkedReloadRequested() }
        claim { client.leaseAction(TAKE_OVER_ANYWAY) }
    }

    /** Shows claiming at once and calls [call]; a claim reports `claiming` right away, so no answer means it was ignored. */
    private suspend fun claim(call: suspend () -> Unit) {
        val token = withContext(Dispatchers.Main) { store.onUseHere() }
        call()
        scope.launch(Dispatchers.Main) {
            delay(USE_HERE_ANSWER)
            store.onUseHereUnanswered(token)
        }
    }

    override suspend fun refresh() {
        withContext(Dispatchers.Main) { store.onParkedReloadRequested() }
        val answer = client.leaseAction(REFRESH)
        withContext(Dispatchers.Main) {
            if (answer == true) {
                holder.onReloadRequested()
            } else {
                // Not offered (e.g. a holder page behind the app's own pre-check scrim), an older page, or no answer.
                Log.i(TAG, "Refresh not taken by the page (${answer ?: "no answer"}): reloading")
                holder.reload()
            }
        }
    }

    override suspend fun turnOffProtection() {
        withContext(Dispatchers.Main) { store.onParkedReloadRequested() }
        onPageAction(client.leaseAction(TURN_OFF_PROTECTION), "Turn off protection")
    }

    override suspend fun turnProtectionOn() {
        // No reload fallback: the off flag survives a plain reload, so only the page can turn it on.
        onPageAction(client.leaseAction(TURN_PROTECTION_ON), "Turn protection on")
    }

    /** A lease action the page answered `true` reloads the page: it gets the load's time limit. */
    private suspend fun onPageAction(answer: Boolean?, action: String) {
        if (answer == true) {
            withContext(Dispatchers.Main) { holder.onReloadRequested() }
        } else {
            Log.w(TAG, "$action not taken by the page")
        }
    }

    override suspend fun continueWithoutProtection() = withContext(Dispatchers.Main) { holder.continueWithoutLease() }

    override val protection: Flow<Protection?> =
        combine(store.info, bridge.isReady) { info, ready -> toProtection(info, ready, appLeaseVersion) }
            .distinctUntilChanged()

    override val protectionStatus: Flow<ProtectionStatus> =
        combine(protection, store.status, store.unprotected, ::toProtectionStatus).distinctUntilChanged()

    override val pageState: Flow<PageState> = holder.pageState

    override val extensionPromptDue: Flow<Boolean> =
        combine(protection, store.status, store.unprotected, promptFlag.shown, ::isExtensionPromptDue)
            .distinctUntilChanged()

    override suspend fun onExtensionPromptShown() = promptFlag.markShown()

    private companion object {
        const val TAG = "LeaseRepository"
        const val TAKE_OVER_ANYWAY = "takeOverAnyway"
        const val REFRESH = "refresh"
        const val TURN_OFF_PROTECTION = "turnOffProtection"
        const val TURN_PROTECTION_ON = "turnProtectionOn"
        val USE_HERE_ANSWER = 5.seconds

        /** How long the scrim may show claiming before it offers Refresh. */
        val CLAIMING_LIMIT = 20.seconds

        /** The page answers within its own 10 s wait; the rest is slack for a busy page. */
        val CONNECT_ANSWER = 12.seconds
    }
}

/**
 * While the main page is in an error state (a rejected login, an unreachable server, SillyTavern's
 * sign-in page) SillyTavern isn't running in it, so there is nothing for the lease to protect:
 * the lease script in that error page can only report its file as unreadable. No parked or
 * restart scrim then, so the screens' own error banner and overlay show with their actions.
 * Commands are still refused (the bridge isn't ready, and [LeaseStateStore] keeps the real state
 * for the pre-check). Protection off and no document start are kept: they aren't about this load.
 * SillyTavern's welcome popup is different: SillyTavern is running and answering it saves
 * settings, so a parked page keeps its scrim and Use here.
 */
internal fun shownLeaseStatus(status: LeaseStatus, page: PageState): LeaseStatus = when {
    page !is PageState.Error || page.error == PageError.SetupNeeded -> status
    status is LeaseStatus.Parked || status is LeaseStatus.VersionMismatch -> LeaseStatus.NotReported
    else -> status
}
