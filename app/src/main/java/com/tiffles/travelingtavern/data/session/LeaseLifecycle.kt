package com.tiffles.travelingtavern.data.session

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.lifecycle.AppForegroundTracker
import com.tiffles.travelingtavern.data.service.ReplyServiceController
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Foreground and background for the session lease, and the page's `setAppState`.
 *
 * **Background** (`isForeground` → `false`): only a holder that isn't generating releases. The
 * marker names the last `leaseState`'s pair and is uploaded from Kotlin ([ReleaseUploader]) at
 * once, on the app scope (Android may freeze the process soon after Home), with a bounded
 * retry: a random 100–200 ms between attempts, at most [MAX_ATTEMPTS] in total. Then
 * `setAppState(false)`, a page flag sent without the lease pre-check.
 *
 * **Return** (a `false` → `true` after the first start, what [AppForegroundTracker.returns]
 * emits): no further release attempt starts; an attempt still in flight is waited for, bounded
 * by [returnWait], before `__ttLease.onForeground()`. Otherwise the page could confirm its
 * pair before the marker lands, and a marker landing afterwards would make a foreground holder
 * look released, so another device could claim without a click. Then the return check: right
 * after the phone wakes, the network can take a second or two to come back, and a lease read in
 * that gap parks the page as unreadable with nothing to retry it. So the lease is read from Kotlin
 * first, each read given up after [serverReadLimit] (a dead connection fails fast), again once
 * every [serverRetry] while it is unreadable, for about [serverWait] (a read in flight can add
 * up to its own limit); any other answer, or the bound running out, goes on (a server that is
 * really down still parks, with every way out). App-started commands sent on the return wait for
 * this check ([ReturnCheck]), so their own pre-check doesn't read in the gap either. Then
 * `onForeground()`, then `setAppState(true)` as [CommandOrigin.Return]: if its pre-check still
 * finds the lease unreadable, it is refused without parking (the page's `onForeground()` decides)
 * and sent once more at the page's next holder report, while the app stays in the foreground,
 * for at most [redoWait].
 *
 * **Reply in the background**: when a holder's reply starts (`busy` turns `true`) with the
 * app in the foreground, the reply service starts (Android 14+, [ReplyServiceController]); it
 * stops once the reply and the release that follows it are done. Going to the background during
 * a reply with the service running defers the release until the reply ends (`busy: false`, which
 * the page reports only once SillyTavern's save of the reply has completed or after its 3 s bound),
 * for at most [backgroundReplyDeadline]; then the reply is interrupted, before Chromium
 * freezes the hidden page. Without the service (Android 12–13, or it couldn't start) the reply
 * is interrupted at once. The interrupt: Stop, then one bounded wait ([interruptWait]) for
 * `busy: false` and the page's report that SillyTavern's save of the partial reply completed
 * (`chatSaved`), so the save lands first, then the release. At the service's time limit in the
 * background (a safety net: the deadline normally comes first), the same interrupt runs before
 * the service stops, bounded by [timeoutStop] so it fits the time Android allows.
 *
 * Call [start] once, from `Application.onCreate`. Runs on the main thread (the app scope).
 */
@Singleton
class LeaseLifecycle internal constructor(
    private val isForeground: StateFlow<Boolean>,
    private val store: LeaseStateStore,
    private val uploader: ReleaseUploader,
    private val client: BridgeClient,
    private val replyService: ReplyServiceController,
    private val reader: LeaseFileReader,
    private val returnCheck: ReturnCheck,
    private val scope: CoroutineScope,
    private val now: () -> Instant = Instant::now,
    private val backoff: () -> Duration = { releaseBackoff() },
    private val returnWait: Duration = RELEASE_ATTEMPT_BUDGET + RETURN_WAIT_MARGIN,
    private val interruptWait: Duration = INTERRUPT_WAIT,
    private val timeoutStop: Duration = TIMEOUT_STOP,
    private val backgroundReplyDeadline: Duration = BACKGROUND_REPLY_DEADLINE,
    private val serverWait: Duration = SERVER_WAIT,
    private val serverRetry: Duration = SERVER_RETRY,
    private val serverReadLimit: Duration = SERVER_READ_LIMIT,
    private val redoWait: Duration = ReturnCheck.REDO_WAIT
) {

    @Inject
    constructor(
        foreground: AppForegroundTracker,
        store: LeaseStateStore,
        uploader: ReleaseUploader,
        client: BridgeClient,
        replyService: ReplyServiceController,
        reader: LeaseFileReader,
        returnCheck: ReturnCheck,
        @ApplicationScope scope: CoroutineScope
    ) : this(foreground.isForeground, store, uploader, client, replyService, reader, returnCheck, scope)

    private var started = false
    private var release: Job? = null
    private var returned = false
    private var appState: Job? = null
    private var serviceRunning = false
    private var releaseWhenReplyEnds = false
    private var interrupt: Job? = null
    private var replyDeadline: Job? = null
    private var serviceToken = 0

    fun start() {
        scope.launch {
            var hasBeenInBackground = false
            isForeground.collect { foreground ->
                when {
                    !foreground -> {
                        if (started) {
                            hasBeenInBackground = true
                            returnCheck.close()
                            onBackground()
                        }
                        sendAppState(false)
                    }
                    hasBeenInBackground -> {
                        hasBeenInBackground = false
                        onReturn()
                    }
                    else -> {
                        started = true
                        sendAppState(true)
                    }
                }
            }
        }
        scope.launch {
            store.status.map { it.isReplying() }.distinctUntilChanged().collect { replying ->
                if (replying) onReplyStarted() else onReplyEnded()
            }
        }
    }

    /**
     * The reply service reached its time limit (called by the service). In the foreground it just
     * stops. In the background the interrupt runs first (or a release after the reply that is still
     * pending finishes), then the service stops, at the latest after [timeoutStop] (Android
     * treats a service that outlives the grace period as not responding); release retries still
     * pending then go on without it.
     */
    fun onReplyServiceTimeout(stopService: () -> Unit) {
        serviceRunning = false
        cancelReplyDeadline()
        val stop = {
            replyService.stop()
            stopService()
        }
        val pending = release?.takeIf { it.isActive } ?: interrupt?.takeIf { it.isActive }
        val job = when {
            isForeground.value -> null
            store.status.value.isReplying() -> {
                Log.i(TAG, "Reply service time limit in the background: interrupting the reply")
                releaseWhenReplyEnds = false
                startInterrupt()
            }
            else -> pending
        }
        if (job == null) {
            Log.i(TAG, "Reply service time limit: stopping it")
            stop()
            return
        }
        scope.launch {
            if (withTimeoutOrNull(timeoutStop) { job.join() } == null) {
                Log.w(TAG, "Release not finished after $timeoutStop; stopping the reply service anyway")
            }
            stop()
        }
    }

    /** Releases if this page is a holder that isn't generating; see [onBackgroundWhileBusy] otherwise. */
    private fun onBackground() {
        returned = false
        val status = store.status.value
        if (status !is LeaseStatus.Holder) {
            Log.d(TAG, "Background: not holder, nothing to release")
            return
        }
        if (status.busy) onBackgroundWhileBusy() else releaseIfHolder()
    }

    /**
     * A reply is generating (`busy`): with the reply service running, it finishes and the release
     * follows when it ends ([onReplyEnded]); without it (Android 12–13, or the service didn't
     * start), the reply is interrupted.
     */
    private fun onBackgroundWhileBusy() {
        if (serviceRunning) {
            Log.i(TAG, "Background while a reply generates: it may finish under the reply service, then releases")
            releaseWhenReplyEnds = true
            replyDeadline = scope.launch {
                delay(backgroundReplyDeadline)
                Log.i(TAG, "Reply still running $backgroundReplyDeadline after going to the background: interrupting it")
                releaseWhenReplyEnds = false
                startInterrupt()
            }
        } else {
            Log.i(TAG, "Background while a reply generates, no reply service: interrupting it")
            startInterrupt()
        }
    }

    /** A holder's reply started: the reply service starts, but only from the foreground. */
    private fun onReplyStarted() {
        when {
            !isForeground.value -> Log.i(TAG, "Reply started in the background: no reply service")
            !replyService.supported || serviceRunning -> Unit
            else -> {
                serviceToken++
                serviceRunning = replyService.start()
            }
        }
    }

    /**
     * The reply ended (or the page stopped being holder). A deferred release goes out at once: the
     * page reports `busy: false` only after SillyTavern's save of the reply has completed, or after
     * its 3 s bound. The service stops once an interrupt or that release has finished, so
     * the process keeps its importance for the upload.
     */
    private fun onReplyEnded() {
        cancelReplyDeadline()
        var finishing: Job? = interrupt?.takeIf { it.isActive }
        if (releaseWhenReplyEnds) {
            releaseWhenReplyEnds = false
            finishing = releaseIfHolder()
            if (finishing != null) Log.i(TAG, "Reply ended in the background: releasing")
        }
        stopServiceAfter(finishing)
    }

    /** Stops the reply service now, or once [job] has finished, unless a new reply restarted it. */
    private fun stopServiceAfter(job: Job?) {
        if (!serviceRunning) return
        serviceRunning = false
        if (job == null || !job.isActive) {
            replyService.stop()
            return
        }
        val token = serviceToken
        job.invokeOnCompletion { if (token == serviceToken && !serviceRunning) replyService.stop() }
    }

    private fun cancelReplyDeadline() {
        replyDeadline?.cancel()
        replyDeadline = null
    }

    /**
     * Stop, then one bounded wait for `busy: false` and the next `chatSaved` (SillyTavern's save of
     * the partial reply lands first; `busy: false` alone comes before ST even sends it), then
     * the release, which goes out even when the wait runs out (nothing generated, so no save; or
     * the save failed to report). Not after a return.
     */
    private fun startInterrupt(): Job {
        interrupt?.takeIf { it.isActive }?.let { return it }
        return scope.launch {
            val savesBefore = store.chatSaves.value
            client.interruptReply()
            store.onReplyInterrupted()
            val settled = withTimeoutOrNull(interruptWait) {
                store.status.first { !it.isReplying() }
                store.chatSaves.first { it > savesBefore }
            } != null
            if (!settled) Log.w(TAG, "No busy: false and chat save within $interruptWait; releasing anyway")
            if (returned) {
                Log.i(TAG, "Returned during the interrupt; no release")
                return@launch
            }
            releaseIfHolder()?.join()
        }.also { interrupt = it }
    }

    /**
     * Starts the release upload if this page is holder (busy or not: an interrupt that ran out
     * of time still releases; a released claim's `busy` is ignored). Null when not holder.
     */
    private fun releaseIfHolder(): Job? {
        val state = store.lastState.value
        val epoch = state?.epoch
        val pageId = state?.pageId
        if (state == null || epoch == null || pageId == null ||
            store.status.value !is LeaseStatus.Holder || state.state != HOLDER
        ) {
            Log.d(TAG, "Not holder, nothing to release")
            return null
        }
        val body = ReleaseMarker.uploadBody(pageId, epoch, now().truncatedTo(ChronoUnit.MILLIS).toString())
        return scope.launch { uploadWithRetry(state.origin, body) }.also { release = it }
    }

    private suspend fun uploadWithRetry(origin: String, body: String) {
        for (attempt in 1..MAX_ATTEMPTS) {
            if (returned) {
                Log.i(TAG, "Returned before the release was written; no more attempts")
                return
            }
            if (uploader.upload(origin, body)) {
                Log.i(TAG, "Release written (attempt $attempt)")
                return
            }
            if (attempt < MAX_ATTEMPTS) delay(backoff())
        }
        Log.w(TAG, "Release not written after $MAX_ATTEMPTS attempts; the other device falls back to Use here")
    }

    /**
     * Waits (bounded) for a release in flight, then for the server (the return check), then
     * `onForeground()`, then `setAppState(true)`.
     */
    private fun onReturn() {
        returned = true
        releaseWhenReplyEnds = false
        cancelReplyDeadline()
        // The interrupt's wait ends here: it would release nothing after a return anyway, and a later
        // background must start fresh (a new reply gets its own interrupt). An upload already in
        // flight runs on as [release], which is waited for below.
        interrupt?.cancel()
        interrupt = null
        val pending = release
        release = null
        val previous = appState
        val check = returnCheck.close()
        appState = scope.launch {
            try {
                if (pending != null && pending.isActive) {
                    val finished = withTimeoutOrNull(returnWait) { pending.join() } != null
                    if (!finished) {
                        pending.cancel()
                        Log.w(TAG, "Release still in flight after $returnWait; checking the lease anyway")
                    }
                }
                awaitServer()
            } finally {
                returnCheck.open(check, store.reports.value)
            }
            // Back in the background during the check (even if its collector hasn't run yet): that
            // background's release stands, and the next return checks again.
            if (!returnCheck.isLatest(check) || !isForeground.value) return@launch
            client.onForeground()
            previous?.join()
            sendReturnAppState(returnCheck.reportsAtOpen)
        }
    }

    /**
     * `setAppState(true)` as a return command; refused (lease still unreadable, or the page parked),
     * it goes again once at the page's next holder report counted after [reports].
     */
    private suspend fun sendReturnAppState(reports: Int) {
        if (client.setAppState(true, CommandOrigin.Return)) return
        Log.i(TAG, "setAppState(true) refused on return; sending it again at the next holder report")
        if (store.awaitHolderReport(reports, isForeground, redoWait)) {
            client.setAppState(true)
        } else {
            Log.i(TAG, "No holder report before leaving or within $redoWait; setAppState(true) not sent again")
        }
    }

    /**
     * The return check: reads the lease while it is unreadable (no network yet), once every
     * [serverRetry], for about [serverWait] (a read in flight can add up to [serverReadLimit]).
     * Stops early if the app goes back to the background (that background's release stands).
     * Nothing to read without a lease in the page (no report yet, unprotected, protection off).
     */
    private suspend fun awaitServer() {
        val origin = store.lastState.value?.origin ?: return
        if (store.status.value == LeaseStatus.Unprotected || store.status.value == LeaseStatus.Off) return
        val answered = withTimeoutOrNull(serverWait) {
            while (isForeground.value && reader.read(origin, serverReadLimit) == LeaseFileRead.Unreadable) {
                delay(serverRetry)
            }
        } != null
        if (!answered) Log.i(TAG, "Lease still unreadable after $serverWait on return; going on")
    }

    /** One `setAppState` at a time, in order (`true` waits for the lease pre-check; `false` isn't checked). */
    private fun sendAppState(foreground: Boolean) {
        val previous = appState
        appState = scope.launch {
            previous?.join()
            client.setAppState(foreground)
        }
    }

    private companion object {
        const val TAG = "LeaseLifecycle"
        const val HOLDER = "holder"
        const val MAX_ATTEMPTS = 3
        val RETURN_WAIT_MARGIN = 500.milliseconds

        /**
         * How long a return waits for the lease to be readable again after the phone wakes. A
         * Samsung on battery needed about 20 s after unlock to reach the server; 30 s leaves a
         * margin. A server that is really down parks through the page's own read after
         * `onForeground()`: at about 30–32 s when reads fail at once, later (plus the page's own
         * read limit) when the server accepts the connection and never answers.
         */
        val SERVER_WAIT = 30.seconds
        val SERVER_RETRY = 1.seconds

        /**
         * Each return-check read's limit. While the network wakes, a read can hang until its limit;
         * the lease file is a few hundred bytes, so 2 s still leaves room for a slow working read.
         * That gives about 10 tries in [SERVER_WAIT] when reads hang, and one a second when they
         * fail at once.
         */
        val SERVER_READ_LIMIT = 2.seconds

        /**
         * The interrupt's one bound, shared by the wait for `busy: false` and the wait for the
         * page's `chatSaved` after Stop. Measured on device, both came within 1.2 s after Stop.
         */
        val INTERRUPT_WAIT = 3.seconds

        /**
         * How long a reply may keep running under the reply service after the app goes to the
         * background before it is interrupted. Chromium freezes a hidden page 60 s after it is
         * hidden (measured on device with WebView 157, no spread between runs), and a frozen page
         * doesn't send SillyTavern's save of the partial reply until it is visible again. The whole interrupt must therefore finish before 60 s: at most
         * [INTERRUPT_WAIT] for `busy: false` and the save (one shared bound) plus one release
         * attempt ([RELEASE_ATTEMPT_BUDGET]) ends 53 s after the deadline starts. The deadline
         * starts at `ProcessLifecycleOwner`'s stop, about 0.7 s after the page turns hidden, so
         * about 6 s are left before the freeze, as margin for other WebView versions.
         */
        val BACKGROUND_REPLY_DEADLINE = 45.seconds

        /**
         * At the time limit, the interrupt gets this long before the service stops: the wait plus
         * one release attempt ([RELEASE_ATTEMPT_BUDGET]), inside the 10 s Android allows
         * after `onTimeout` before it treats the app as not responding (measured on device).
         */
        val TIMEOUT_STOP = INTERRUPT_WAIT + RELEASE_ATTEMPT_BUDGET + 500.milliseconds
    }
}

/** A holder generating a reply (`busy`). */
private fun LeaseStatus.isReplying(): Boolean = this is LeaseStatus.Holder && busy

/** The wait before another release attempt: a random 100–200 ms. */
internal fun releaseBackoff(random: Random = Random): Duration = random.nextLong(100L, 201L).milliseconds
