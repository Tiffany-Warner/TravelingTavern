package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageState

/**
 * Whether a load whose time ran out is given up on. A load the app started is `Loading` until it
 * ends; an HTTP or network error already ended it otherwise. A reload the app didn't start leaves
 * the state as it was until its page starts, so [reloadPending] with the WebView's [progress] below
 * 100 tells it is still waiting; a reload the page cancelled (progress 100) has nothing to give up on.
 */
fun shouldGiveUp(state: PageState, reloadPending: Boolean, progress: Int): Boolean =
    state is PageState.Loading || (reloadPending && progress < FULL_PROGRESS)

private const val FULL_PROGRESS = 100
