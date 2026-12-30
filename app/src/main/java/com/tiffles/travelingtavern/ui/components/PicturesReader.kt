package com.tiffles.travelingtavern.ui.components

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.PageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** How reading a page's pictures goes. [isConnecting]: they are read again after a [problem], which doesn't show meanwhile. */
data class PicturesStatus(val problem: PicturesProblem? = null, val isConnecting: Boolean = false)

/**
 * Reads the list of a page's pictures: when the page shows, when SillyTavern has started again, at a tap on Retry, and by itself
 * while nothing answers and the page shows. Never during a change ([isChanging]): a list read meanwhile would change what the user
 * was told. [read] keeps what it got and returns what went wrong, null when it worked.
 */
class PicturesReader(
    private val scope: CoroutineScope,
    private val page: PageRepository,
    private val isChanging: () -> Boolean,
    private val read: suspend () -> PicturesProblem?
) {
    private val own = MutableStateFlow(PicturesStatus())

    val status: Flow<PicturesStatus> = combine(own, page.pageState) { now, pageState ->
        when {
            now.isConnecting -> now.copy(problem = null)
            pageState is PageState.Error -> now.copy(problem = PicturesProblem.NotConnected(pageState.error))
            else -> now
        }
    }

    /** Nothing answered the last time. */
    val isOutOfReach: Boolean get() = own.value.problem == OUT_OF_REACH

    /** The page is on the screen, with the app in front. */
    var isShown = false
        private set

    /** Reads, and the waits between them. */
    private var work: Job? = null
    private var isReading = false

    /** Runs as long as a tap on Retry has to be seen to do something, also when the read fails at once. */
    private var tapShows: Job? = null

    /** A read was asked for during a change, or cut short by it: it follows once the change is over. */
    private var readsAfterChange = false

    init {
        // A page that starts again has forgotten what it was asked.
        scope.launch { page.pageReady.collect { readAgain() } }
        scope.launch {
            page.pageState.filterIsInstance<PageState.Error>().collect {
                if (isChanging()) readAfterChange() else if (isShown && work?.isActive != true) start(isConnecting = false)
            }
        }
    }

    fun onShown() {
        isShown = true
        readAgain()
    }

    /** A read that is on its way goes on; no other follows it. */
    fun onHidden() {
        isShown = false
        if (!isReading) work?.cancel()
    }

    /** Retry. A read that is on its way isn't started over, only shown. During a change it follows the change. */
    fun retry() {
        if (isChanging()) {
            own.update { it.copy(isConnecting = true) }
            readAfterChange()
            loadPage { true }
            return
        }
        tapShows?.cancel()
        tapShows = scope.launch { delay(TAP_SHOWS) }
        if (isReading) own.update { it.copy(isConnecting = true) } else start(isConnecting = true, loadsPage = { true })
    }

    /** A list asked for before a change may be older than it. The change needs the SillyTavern page, so one that wasn't reached is loaded. */
    fun onChangeStarts() {
        readsAfterChange = work?.isActive == true
        stop()
        own.update { it.copy(isConnecting = false) }
        loadPage(::isUnreachable)
    }

    /** The list has to be read once the change is over. */
    fun readAfterChange() {
        readsAfterChange = true
    }

    /** The list came along with a change. */
    fun onReadWithChange() {
        own.value = PicturesStatus()
    }

    fun onChangeEnds() {
        if (!readsAfterChange && own.value.problem == null) return
        readsAfterChange = false
        readAgain()
    }

    private fun readAgain() {
        if (isChanging()) return readAfterChange()
        start(isConnecting = own.value.let { it.isConnecting || it.problem != null }, loadsPage = ::isUnreachable)
    }

    private fun stop() {
        work?.cancel()
        isReading = false
    }

    private fun isUnreachable(error: PageError) = error == PageError.Unreachable

    /** Loads the SillyTavern page again when it failed with an error that [isMeant]. */
    private fun loadPage(isMeant: (PageError) -> Boolean) {
        scope.launch { (page.pageState.first() as? PageState.Error)?.let { if (isMeant(it.error)) page.retry() } }
    }

    /** [loadsPage]: after which of its errors the first read loads the SillyTavern page too. Each one after a wait does when it wasn't reached. */
    private fun start(isConnecting: Boolean, loadsPage: (PageError) -> Boolean = { false }) {
        stop()
        own.update { it.copy(isConnecting = isConnecting) }
        work = scope.launch {
            var tries = 0
            while (true) {
                isReading = true
                val problem = readOnce(if (tries == 0) loadsPage else ::isUnreachable)
                if (problem != null) tapShows?.join()
                isReading = false
                own.value = PicturesStatus(problem)
                if (problem != OUT_OF_REACH || !isShown) return@launch
                delay(WAITS[tries.coerceAtMost(WAITS.lastIndex)])
                tries++
            }
        }
    }

    /** [loadsPage]: after which of its errors the SillyTavern page is loaded first. When that fails, the list can't come any more. */
    private suspend fun readOnce(loadsPage: (PageError) -> Boolean): PicturesProblem? {
        val isLoading = (page.pageState.first() as? PageState.Error)?.let { loadsPage(it.error) } == true
        if (isLoading) page.retry()
        val pageFails = page.pageState.dropWhile { isLoading && it is PageState.Error }
            .filterIsInstance<PageState.Error>().map<_, PicturesProblem?> { PicturesProblem.NotConnected(it.error) }
        return merge(pageFails, flow { emit(read()) }).first()
    }

    internal companion object {
        /** Between two reads; the last one stays. */
        val WAITS = listOf(5.seconds, 10.seconds, 20.seconds, 30.seconds)
        val TAP_SHOWS = 500.milliseconds
        private val OUT_OF_REACH = PicturesProblem.NotConnected(PageError.Unreachable)
    }
}
