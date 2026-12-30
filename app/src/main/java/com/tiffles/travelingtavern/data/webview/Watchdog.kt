package com.tiffles.travelingtavern.data.webview

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One timer at a time: [start] runs its callback after [timeout] unless [cancel] or the next
 * [start] comes first. The WebView host keeps two, one per load and one per page start.
 */
class Watchdog(
    private val scope: CoroutineScope,
    private val timeout: Duration
) {
    private var job: Job? = null

    /** Starts the clock again; [onTimeout] runs after [timeout] unless [cancel] or the next [start] comes first. */
    fun start(onTimeout: () -> Unit) {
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
        /**
         * How long a page load waits for the server to answer. A connection that is silently
         * dropped (e.g. Tailscale off) otherwise waits for the WebView's own timeout, about two
         * minutes. A little longer than the Connect screen's 10 s test, since a page load is more
         * than one request.
         */
        val LOAD_TIMEOUT = 15.seconds

        /**
         * How long a page that began to show has to finish loading, and then how long one that loaded on the
         * saved server has to start SillyTavern (the bridge
         * reports `ready`) before the app shows an error instead of spinning forever. `ready` came
         * about 3 s after the page finished on the emulator: a wide margin for a slow phone.
         */
        val START_TIMEOUT = 30.seconds
    }
}
