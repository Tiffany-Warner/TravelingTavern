package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus

/**
 * Whether a page that is still without `ready` when the start [Watchdog] runs out should say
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
