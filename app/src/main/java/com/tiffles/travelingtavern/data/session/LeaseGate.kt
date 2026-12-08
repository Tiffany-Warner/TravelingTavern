package com.tiffles.travelingtavern.data.session

import android.util.Log
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** Reads the lease file from the page's origin. */
interface LeaseFileReader {

    /** One read, given up after [limit] (unreadable). */
    suspend fun read(origin: String, limit: Duration = READ_LIMIT): LeaseFileRead

    companion object {
        /** The usual limit (the pre-check's): a command is never left waiting long on an unreachable server. */
        val READ_LIMIT = 5.seconds
    }
}

/**
 * Who started a bridge command. [User]: a tap; its wait shows the loading bar and a
 * refusal for lack of a first report shows "still loading". [App]: the app on its own (leaving
 * Chat, a screen's automatic refresh, token counts while typing); the same check, but waiting and
 * refusals are only logged, and nothing retries it. [Return]: the app's own commands right after
 * a return's lease check (the Chats list, `reloadChat()`, `setAppState(true)`): like [App], but an
 * unreadable lease refuses it without parking, since the page's `onForeground()` reads the lease
 * itself and parks if the server is really down; the caller sends it again at the page's next
 * holder report.
 */
enum class CommandOrigin { User, App, Return }

/** The pre-check's answer for one bridge command. */
sealed interface LeaseCheck {

    /** Run the command. */
    data object Allowed : LeaseCheck

    /** Don't run it. The scrim (or the "still loading" message) already says why. */
    data object Refused : LeaseCheck

    /** Don't run it, and call `__ttLease.onForeground()` so the page parks too. */
    data object RefusedPageMustCheck : LeaseCheck
}

/**
 * The Kotlin lease pre-check, run before every bridge command that isn't exempt. Call on the
 * main thread ([LeaseStateStore] is written there).
 *
 * - Unprotected (no lease reports in the page) or Off (protection turned off): allowed with no check
 * - Not reported yet: waits up to [firstReportTimeout] for the page's first `leaseState`
 *   ([waiting] is true meanwhile for a [CommandOrigin.User] command), then checks; none →
 *   refused ([stillLoading] fires for a user command; an app command is refused quietly)
 * - Parked, version mismatch, no document start: refused up front
 * - Holder: the lease file's (`holder`, `epoch`) must equal the last `leaseState`'s (`pageId`,
 *   `epoch`); a matching read at most [reuse] old is reused. Changed, missing or unreadable →
 *   parked at once ([LeaseStateStore.onPreCheckFailed]) and [LeaseCheck.RefusedPageMustCheck].
 *   A read the server refused (401/403) reloads the page once instead ([LoginRefusalReload]),
 *   then parks as unreadable. An unreadable read for a [CommandOrigin.Return] command only refuses it
 *
 * Logs carry outcomes only, never the file, the pair, cookies or URLs.
 */
@Singleton
class LeaseGate internal constructor(
    private val store: LeaseStateStore,
    private val reader: LeaseFileReader,
    private val refusalReload: (status: Int) -> Boolean,
    private val clock: () -> Long,
    private val firstReportTimeout: Duration = FIRST_REPORT_TIMEOUT,
    private val reuse: Duration = REUSE
) {

    @Inject
    constructor(store: LeaseStateStore, reader: LeaseFileReader, refusalReload: LoginRefusalReload) :
        this(store, reader, refusalReload::onRefused, clock = { System.nanoTime() / NANOS_PER_MS })

    private val mutex = Mutex()
    private var lastMatch: Match? = null
    private val waitingCount = MutableStateFlow(0)
    private val _waiting = MutableStateFlow(false)
    private val _stillLoading = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** A user-started command is waiting for the page's first `leaseState`: the loading bar shows. */
    val waiting: StateFlow<Boolean> = _waiting.asStateFlow()

    /** A user-started command was refused because the page never reported: "SillyTavern is still loading…". */
    val stillLoading: SharedFlow<Unit> = _stillLoading.asSharedFlow()

    /** See [LeaseStateStore.isOnlyWriter]. */
    fun isOnlyWriter(): Boolean = store.isOnlyWriter()

    suspend fun check(origin: CommandOrigin = CommandOrigin.User): LeaseCheck {
        val status = awaitFirstReport(showWaiting = origin == CommandOrigin.User)
        if (status == null) {
            if (origin == CommandOrigin.User) {
                Log.i(TAG, "Command refused: no leaseState within $firstReportTimeout")
                _stillLoading.tryEmit(Unit)
            } else {
                Log.i(TAG, "App command refused quietly: no leaseState within $firstReportTimeout")
            }
            return LeaseCheck.Refused
        }
        return when (status) {
            // Nothing to check: no lease runs in the page (Off: the user turned it off).
            LeaseStatus.Unprotected, LeaseStatus.Off -> LeaseCheck.Allowed
            is LeaseStatus.Holder -> checkPair(origin)
            else -> {
                Log.d(TAG, "Command refused: ${status.label()}")
                LeaseCheck.Refused
            }
        }
    }

    /**
     * The current status, or the first reported one within the bound; null if none came.
     * [showWaiting]: count towards [waiting] meanwhile.
     */
    private suspend fun awaitFirstReport(showWaiting: Boolean): LeaseStatus? {
        val now = store.status.value
        if (now != LeaseStatus.NotReported) return now
        if (showWaiting) setWaiting(+1)
        try {
            return withTimeoutOrNull(firstReportTimeout) {
                store.status.first { it != LeaseStatus.NotReported }
            }
        } finally {
            if (showWaiting) setWaiting(-1)
        }
    }

    private fun setWaiting(delta: Int) {
        waitingCount.update { it + delta }
        _waiting.value = waitingCount.value > 0
    }

    /** One check at a time, so commands sent together share one read. */
    private suspend fun checkPair(origin: CommandOrigin): LeaseCheck = mutex.withLock {
        var state = store.lastState.value ?: return LeaseCheck.Refused
        repeat(PAIR_READ_ATTEMPTS) {
            val pair = Pair(state.pageId, state.epoch)
            lastMatch?.let { if (it.pair == pair && clock() - it.at <= reuse.inWholeMilliseconds) return LeaseCheck.Allowed }
            val read = reader.read(state.origin)
            val current = store.lastState.value
            if (store.status.value !is LeaseStatus.Holder || current == null) return LeaseCheck.Refused
            // The page reported again during the read (its own epoch bump): read once more.
            if (current.pageId != state.pageId || current.epoch != state.epoch) {
                state = current
                return@repeat
            }
            if (read == LeaseFileRead.Unreadable && origin == CommandOrigin.Return) {
                Log.i(TAG, "Return command refused: lease unreadable; the page's own check decides")
                return LeaseCheck.Refused
            }
            return decide(read, pair)
        }
        Log.w(TAG, "Lease state kept changing during the check; command refused")
        LeaseCheck.Refused
    }

    private fun decide(read: LeaseFileRead, pair: Pair<String?, Long?>): LeaseCheck {
        val reason = when (read) {
            is LeaseFileRead.Found ->
                if (read.holder == pair.first && read.epoch == pair.second) {
                    lastMatch = Match(pair, clock())
                    return LeaseCheck.Allowed
                } else {
                    ParkReason.Lost
                }
            LeaseFileRead.Missing -> ParkReason.Lost
            LeaseFileRead.UnknownFormat -> ParkReason.UnknownFormat
            LeaseFileRead.Unreadable -> ParkReason.Unreadable
            // The page reloads once to show the login or sign-in state; after that, as unreadable.
            is LeaseFileRead.Refused -> if (refusalReload(read.status)) return LeaseCheck.Refused else ParkReason.Unreadable
        }
        Log.w(TAG, "Pre-check failed (${read.label()}); parked, command refused")
        lastMatch = null
        store.onPreCheckFailed(reason)
        return LeaseCheck.RefusedPageMustCheck
    }

    private data class Match(val pair: Pair<String?, Long?>, val at: Long)

    private fun LeaseStatus.label(): String = this::class.simpleName.orEmpty()

    private fun LeaseFileRead.label(): String = when (this) {
        is LeaseFileRead.Found -> "pair changed"
        LeaseFileRead.Missing -> "no lease file"
        LeaseFileRead.UnknownFormat -> "unknown format"
        LeaseFileRead.Unreadable -> "unreadable"
        is LeaseFileRead.Refused -> "refused $status"
    }

    internal companion object {
        const val TAG = "LeaseGate"
        val FIRST_REPORT_TIMEOUT = 5.seconds
        val REUSE = 2.seconds
        const val PAIR_READ_ATTEMPTS = 2
        const val NANOS_PER_MS = 1_000_000L
    }
}
