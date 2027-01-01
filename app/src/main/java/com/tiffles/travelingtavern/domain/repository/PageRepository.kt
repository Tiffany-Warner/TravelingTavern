package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.PageState
import kotlinx.coroutines.flow.Flow

/** The SillyTavern page itself: its load state, when a fresh page is ready, and reloading it. */
interface PageRepository {
    /** The page's load state: loading, ready, or an error page (unreachable, login failed…). */
    val pageState: Flow<PageState>

    /**
     * Emits each time a freshly loaded SillyTavern page reports it is ready (after a reload, Use
     * here or a takeover). An event, never the current state: a page that is about to be replaced
     * doesn't count.
     */
    val pageReady: Flow<Unit>

    /** Emits when the page tried to save a file on the phone (an export), which the app can't do. */
    val filesNotSaved: Flow<Unit>

    /** Emits when full SillyTavern was left with a window open that has unsaved text or may wait for an answer. It stays open there. */
    val windowLeftOpen: Flow<Unit>

    /**
     * Reloads the SillyTavern page and waits for the new page to be ready, at most the page-ready
     * bound. False if it wasn't ready in time (server unreachable, page parked or stuck).
     */
    suspend fun reloadPage(): Boolean

    /** Reloads the SillyTavern page after an error page (Retry); doesn't wait for it. */
    fun retry()
}
