package com.tiffles.travelingtavern.data.session

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds app-started commands on a return until [LeaseLifecycle]'s return check has read the lease.
 * Right after the phone wakes, the network can take a second or two to come back; a command's
 * pre-check reading in that gap would park the app as unreadable.
 *
 * Closed when the app goes to the background (so a command sent at the moment of the return
 * already waits) and again when the return starts; opened when that return's check ends. Each
 * [close] returns a token and only the latest one opens it, so a check from an earlier return
 * that ends late can't open it during a later background. Call on the main thread.
 */
@Singleton
class ReturnCheck @Inject constructor() {

    private val open = MutableStateFlow(true)
    private var token = 0

    /**
     * The lease report count ([LeaseStateStore.reports]) when the latest check ended, just before
     * `onForeground()`: a refused return command waits for a report counted after it.
     */
    var reportsAtOpen: Int = 0
        private set

    /** Holds commands from now on; pass the result to [open]. */
    fun close(): Int {
        token++
        open.value = false
        return token
    }

    /** Lets held commands go, unless a later [close] came since [closedWith]; [reports] becomes [reportsAtOpen]. */
    fun open(closedWith: Int, reports: Int) {
        if (closedWith != token) return
        reportsAtOpen = reports
        open.value = true
    }

    /** True while no later [close] came since [closedWith] (the app hasn't left again). */
    fun isLatest(closedWith: Int): Boolean = closedWith == token

    /**
     * Waits until the return check has ended, for at most [limit] (a safety bound: the check
     * itself is bounded). True if it ended, false if [limit] ran out.
     */
    suspend fun await(limit: Duration): Boolean = withTimeoutOrNull(limit) { open.first { it } } != null

    companion object {
        /**
         * How long a return command refused right after the check waits for the page's next holder
         * report (its `onForeground()` answer) before it is sent once more; it also stops waiting
         * when the app leaves the foreground.
         */
        val REDO_WAIT = 60.seconds
    }
}
