package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Notices a page that loaded on the saved server but never started SillyTavern (the bridge never
 * reported `ready`), so the app shows an error instead of spinning forever. One timer per load:
 * started when the page finishes, cancelled when the next one starts.
 */
class StartWatchdog(
    private val scope: CoroutineScope,
    private val timeout: Duration = DEFAULT_TIMEOUT
) {
    private var job: Job? = null

    /** The page finished; [onTimeout] runs after [timeout] unless [cancel] comes first. */
    fun onPageFinished(onTimeout: () -> Unit) {
        job?.cancel()
        job = scope.launch {
            delay(timeout)
            job = null
            onTimeout()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }

    companion object {
        /** `ready` came about 3 s after the page finished on the emulator: a wide margin for a slow phone. */
        val DEFAULT_TIMEOUT = 30.seconds
    }
}

/**
 * Whether a page that is still without `ready` when [StartWatchdog] runs out should say
 * SillyTavern didn't start. Not when the load already failed (its own error shows), not while
 * SillyTavern waits for its welcome popup ([setupNeeded]), and not while the lease keeps
 * SillyTavern from starting on purpose (a parked page, a restart or WebView update needed): its
 * scrim already says why and offers the ways out.
 */
fun isNotStarted(page: PageState, bridgeReady: Boolean, setupNeeded: Boolean, lease: LeaseStatus): Boolean =
    page == PageState.Ready && !bridgeReady && !setupNeeded && when (lease) {
        is LeaseStatus.Parked, is LeaseStatus.VersionMismatch, LeaseStatus.NoDocumentStart -> false
        LeaseStatus.NotReported, is LeaseStatus.Holder, LeaseStatus.Off, LeaseStatus.Unprotected -> true
    }
