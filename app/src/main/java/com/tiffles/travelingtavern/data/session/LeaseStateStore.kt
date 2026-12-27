package com.tiffles.travelingtavern.data.session

import android.util.Log
import com.tiffles.travelingtavern.BuildConfig
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.domain.model.session.LeaseAction
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelBanner
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The session lease as the app sees it: the page's last `leaseState` and `leaseInfo` (reset on
 * every page load) and the app-only states. Fed by [BridgeRepository] and the WebView host.
 * Main thread only for writes; the flows can be read from anywhere.
 *
 * [status] precedence: no document start (unless continued without protection), then protection
 * off (the page runs no lease code, so a version mismatch doesn't matter), then a lease version
 * mismatch (not while unprotected), then a Use here or Take over anyway waiting for the page's
 * answer, then a failed pre-check, then the page's state, then [LeaseStatus.Unprotected].
 * Every parked state carries its ways out (never stuck); claiming gets Refresh once it has
 * lasted the app's limit ([onClaimingTooLong]). Unprotected, an extension installed in
 * SillyTavern can still run its own lease (late, after SillyTavern's first requests): its state
 * then wins, so a parked page gets the scrim instead of hanging with its requests held.
 */
@Singleton
class LeaseStateStore internal constructor(private val appLeaseVersion: Int) {

    @Inject
    constructor() : this(BuildConfig.LEASE_VERSION)

    private var documentStartSupported = true
    private var useHereToken = 0
    private var useHerePending = false
    private var preCheckPark: ParkReason? = null
    private var appReloadRequested = false
    private var claimingTooLong = false
    private var connectToken = 0
    private val _lastState = MutableStateFlow<BridgeMessage.LeaseState?>(null)
    private val _info = MutableStateFlow<BridgeMessage.LeaseInfo?>(null)
    private val _status = MutableStateFlow<LeaseStatus>(LeaseStatus.NotReported)
    private val _unprotected = MutableStateFlow(false)
    private val _replyInterrupted = MutableStateFlow(false)
    private val _interrupts = MutableStateFlow(0)
    private val _chatSaves = MutableStateFlow(0)
    private val _askingService = MutableStateFlow(false)
    private val _reports = MutableStateFlow(0)
    private val _modelBanner = MutableStateFlow<ModelBanner?>(null)
    // No replay: a notice nobody is collecting at that moment (Chat not on screen) is dropped.
    private val _replyNotStarted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The current load's last `leaseState` (pair, origin, `busy`) for the pre-check and release. Null until reported. */
    val lastState: StateFlow<BridgeMessage.LeaseState?> = _lastState.asStateFlow()

    /** The current load's last `leaseInfo` (extension prompts). Null until reported. */
    val info: StateFlow<BridgeMessage.LeaseInfo?> = _info.asStateFlow()

    /** The current load's `leaseInfo` reports a desktop extension. False until reported (unknown counts as none). */
    val extensionReported: Flow<Boolean> = _info.map { it?.extensionLeaseVersion != null }

    /** What the parked scrim and the pre-check go by. */
    val status: StateFlow<LeaseStatus> = _status.asStateFlow()

    /** Continue without protection was chosen (this process only): the warning banner shows. */
    val unprotected: StateFlow<Boolean> = _unprotected.asStateFlow()

    /**
     * How many `leaseState` reports pages have sent in this process, counted after [status] is
     * updated, so a report that repeats the last state still counts.
     */
    val reports: StateFlow<Int> = _reports.asStateFlow()

    /** How many `chatSaved` reports the page has sent (the interrupt waits for the next one). */
    val chatSaves: StateFlow<Int> = _chatSaves.asStateFlow()

    /** The page is waiting for a voice, a text or a picture from a service. */
    val askingService: StateFlow<Boolean> = _askingService.asStateFlow()

    /** A reply was stopped because the app went to the background, not yet shown in Chat. */
    val replyInterrupted: StateFlow<Boolean> = _replyInterrupted.asStateFlow()

    /** How often the app stopped what SillyTavern was writing because it was in the background. */
    val interrupts: StateFlow<Int> = _interrupts.asStateFlow()

    /** The Chat screen's "Not connected to a model" banner, or null when it isn't shown. */
    val modelBanner: StateFlow<ModelBanner?> = _modelBanner.asStateFlow()

    /**
     * The page couldn't start a reply (`leaseNotice` `replyNotStarted`). Not replayed: only a
     * collector present when it happens (the Chat screen on view) gets it.
     */
    val replyNotStarted: SharedFlow<Unit> = _replyNotStarted.asSharedFlow()

    /**
     * A takeover is reloading the page: the last `leaseState` reason is `claiming` or
     * `reloadPending`, whatever [status] shows. Reset with the page, like [lastState].
     */
    val isTakeoverReload: Boolean
        get() = appReloadRequested || _lastState.value?.reason in TAKEOVER_REASONS

    /**
     * The user confirmed a scrim action that reloads a parked page (Refresh, Take over anyway, Turn
     * off protection), or Refresh on the banner for a reply stuck saving: its stale edits or stuck save
     * may be discarded, so [isTakeoverReload] until the next page load.
     */
    fun onParkedReloadRequested() {
        appReloadRequested = true
    }

    fun onLeaseState(message: BridgeMessage.LeaseState) {
        _lastState.value = message
        // The banner lasts until SillyTavern connects or this page stops holding the lease.
        if (message.connected || message.state != HOLDER) _modelBanner.value = null
        useHerePending = false
        preCheckPark = null
        publish()
        _reports.value++
    }

    /**
     * Waits for a `leaseState` report counted after [after] (a [reports] value) that leaves the
     * page holder. False if the app leaves the foreground ([foreground] turns false) or [limit]
     * runs out first.
     */
    suspend fun awaitHolderReport(after: Int, foreground: StateFlow<Boolean>, limit: Duration): Boolean =
        withTimeoutOrNull(limit) {
            combine(_reports, foreground) { count, inForeground ->
                when {
                    !inForeground -> false
                    count > after && _status.value is LeaseStatus.Holder -> true
                    else -> null
                }
            }.filterNotNull().first()
        } == true

    fun onLeaseInfo(message: BridgeMessage.LeaseInfo) {
        if (message.leaseVersion != appLeaseVersion) {
            Log.w(TAG, "Page runs lease version ${message.leaseVersion}, the app bundles $appLeaseVersion")
        }
        _info.value = message
        publish()
    }

    /** A new page load: nothing the previous one reported still holds. */
    fun onPageStarted() {
        Log.d(TAG, "Page started: lease state reset")
        _lastState.value = null
        _info.value = null
        _modelBanner.value = null
        connectToken++
        useHerePending = false
        preCheckPark = null
        appReloadRequested = false
        _askingService.value = false
        publish()
    }

    /** A `leaseNotice`. Unknown kinds are ignored. */
    fun onLeaseNotice(message: BridgeMessage.LeaseNotice) {
        when (message.kind) {
            NOTICE_NOT_CONNECTED -> onNotConnected()
            NOTICE_REPLY_NOT_STARTED -> _replyNotStarted.tryEmit(Unit)
            else -> Log.d(TAG, "Ignored unknown lease notice: ${message.kind}")
        }
    }

    /** Shows the banner, unless a later report already says connected or not holder. */
    private fun onNotConnected() {
        val state = _lastState.value
        if (state == null || state.state != HOLDER || state.connected) return
        if (_modelBanner.value == null) _modelBanner.value = ModelBanner()
    }

    /**
     * Connect was tapped on the banner. Returns a token for [onConnectFinished], or null when
     * there's nothing to do: no banner, or a Connect already running.
     */
    fun onConnectStarted(): Int? {
        val banner = _modelBanner.value ?: return null
        if (banner.connecting) return null
        _modelBanner.value = banner.copy(connecting = true)
        return ++connectToken
    }

    /**
     * Connect ended. [tried] false: it never reached the page (refused by the pre-check), so the
     * banner stays as it was. [connected] false after a try: the banner points to API Connections.
     * A banner already cleared (SillyTavern connected, parked, page load) stays cleared, and a
     * Connect from before a page load (an older [token]) leaves the new load's banner alone.
     */
    fun onConnectFinished(token: Int, tried: Boolean, connected: Boolean) {
        if (token != connectToken) return
        val banner = _modelBanner.value ?: return
        _modelBanner.value = when {
            tried && !connected -> ModelBanner(stillNotConnected = true)
            else -> banner.copy(connecting = false)
        }
    }

    /**
     * Use here or Take over anyway was tapped: a parked page shows claiming at once, until its next
     * `leaseState` or page load. Returns a token for [onUseHereUnanswered].
     */
    fun onUseHere(): Int {
        useHerePending = true
        publish()
        return ++useHereToken
    }

    /**
     * The page didn't answer Use here (it ignores a tap it can't act on and then reports
     * nothing): back to its last state, also dropping a failed pre-check's parked state (a
     * holder page that never reports again would otherwise stay covered). A token from an
     * earlier tap does nothing.
     */
    fun onUseHereUnanswered(token: Int) {
        if (!useHerePending || token != useHereToken) return
        useHerePending = false
        preCheckPark = null
        publish()
    }

    /**
     * The Kotlin pre-check found the lease's pair changed or the file unreadable: show
     * parked with [reason] at once, until the page's next `leaseState` (or a page load).
     */
    fun onPreCheckFailed(reason: ParkReason) {
        preCheckPark = reason
        publish()
    }

    /**
     * The status has been claiming for the app's limit: the page's own steps all end by then, so
     * it may have stopped running. Refresh is offered until the status leaves claiming.
     */
    fun onClaimingTooLong() {
        if ((_status.value as? LeaseStatus.Parked)?.reason != ParkReason.Claiming) return
        Log.w(TAG, "Still claiming after the app's limit: Refresh offered")
        claimingTooLong = true
        publish()
    }

    /** The page reported that its chat save after the interrupt's Stop completed. */
    fun onChatSaved() {
        _chatSaves.value++
    }

    /** A `serviceRequest`: the page waits for a service, or its last request is over. */
    fun onServiceRequest(running: Boolean) {
        _askingService.value = running
    }

    /** The background interrupt stopped a reply: the Chat screen tells the user on return. */
    fun onReplyInterrupted() {
        _replyInterrupted.value = true
        _interrupts.value++
    }

    /** The Chat screen showed the interrupted-reply notice, or it was a character's draft, which has its own. */
    fun onReplyInterruptedShown() {
        _replyInterrupted.value = false
    }

    /** Continue without protection: SillyTavern loads without the lease for this process. */
    fun onContinueWithoutProtection() {
        _unprotected.value = true
        publish()
    }

    /**
     * True when no other page can have written SillyTavern's data since this page last read it:
     * this page holds the lease, protection is on, and the desktop extension reported (so every
     * page that writes holds the lease first).
     */
    fun isOnlyWriter(): Boolean =
        _status.value is LeaseStatus.Holder && !_unprotected.value && _info.value?.extensionLeaseVersion != null

    /** `WebViewFeature.DOCUMENT_START_SCRIPT` is missing: SillyTavern won't be loaded. */
    fun onDocumentStartUnsupported() {
        documentStartSupported = false
        publish()
    }

    private fun publish() {
        val status = baseStatus()
        val claiming = (status as? LeaseStatus.Parked)?.reason == ParkReason.Claiming
        if (!claiming) claimingTooLong = false
        _status.value = if (claiming && claimingTooLong) {
            (status as LeaseStatus.Parked).copy(actions = refreshFirst(status.actions))
        } else {
            status
        }
    }

    private fun baseStatus(): LeaseStatus {
        val info = _info.value
        val state = _lastState.value
        val unprotected = _unprotected.value
        val pageStatus = preCheckPark?.let { LeaseStatus.Parked(it, preCheckActions(it)) } ?: state?.toLeaseStatus()
        return when {
            !documentStartSupported && !unprotected -> LeaseStatus.NoDocumentStart
            pageStatus == LeaseStatus.Off -> LeaseStatus.Off
            !unprotected && info != null && info.leaseVersion != appLeaseVersion ->
                LeaseStatus.VersionMismatch(withContinue(refreshFirst(pageActions(state?.actions))))
            useHerePending && pageStatus is LeaseStatus.Parked -> LeaseStatus.Parked(ParkReason.Claiming)
            pageStatus is LeaseStatus.Parked && pageStatus.reason is ParkReason.Unknown && !unprotected ->
                pageStatus.copy(actions = withContinue(pageStatus.actions))
            pageStatus != null -> pageStatus
            unprotected -> LeaseStatus.Unprotected
            else -> LeaseStatus.NotReported
        }
    }

    /**
     * Only the page can turn its protection off: where it doesn't offer that (an unknown state,
     * Restart needed), the app's own Continue without protection comes last, so a reload that ends
     * in the same state can't trap the user.
     */
    private fun withContinue(actions: List<LeaseAction>): List<LeaseAction> =
        if (LeaseAction.TurnOffProtection in actions) actions else actions + LeaseAction.ContinueWithoutProtection

    private companion object {
        const val TAG = "LeaseStateStore"
        const val HOLDER = "holder"
        const val NOTICE_NOT_CONNECTED = "notConnected"
        const val NOTICE_REPLY_NOT_STARTED = "replyNotStarted"
        val TAKEOVER_REASONS = setOf("claiming", "reloadPending")
    }
}
