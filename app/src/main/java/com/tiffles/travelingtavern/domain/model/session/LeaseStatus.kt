package com.tiffles.travelingtavern.domain.model.session

/**
 * Whether this phone's SillyTavern page may write (session lease). Comes from the page's
 * `leaseState`, plus states only the app knows ([VersionMismatch], [NoDocumentStart], [Unprotected]).
 */
sealed interface LeaseStatus {

    /** The current page load hasn't reported yet (or is still loading). */
    data object NotReported : LeaseStatus

    /** This page holds the lease. [busy]: it is generating a reply; [connected]: to a model. */
    data class Holder(val busy: Boolean, val connected: Boolean) : LeaseStatus

    /**
     * Another page holds the lease, this page is taking over, or something went wrong. Requests are
     * held. [actions]: the ways out to show, primary first, so the user is never stuck. [busy]: the
     * page still reports a reply generating, as it can while parked as [ParkReason.FileNotLoaded]
     * (still holder in the lease file, its chat save passes).
     */
    data class Parked(
        val reason: ParkReason,
        val actions: List<LeaseAction> = emptyList(),
        val busy: Boolean = false
    ) : LeaseStatus

    /**
     * Protection is off in this page (the user's Turn off protection): the lease stands down,
     * nothing is checked or released. Lasts until Turn protection back on, or the app is closed.
     */
    data object Off : LeaseStatus

    /** App only: the page runs lease code other than the app's own copy. [actions]: the ways out. */
    data class VersionMismatch(val actions: List<LeaseAction> = listOf(LeaseAction.Refresh)) : LeaseStatus

    /** App only: the WebView can't inject scripts at document start, so SillyTavern isn't loaded. */
    data object NoDocumentStart : LeaseStatus

    /**
     * App only: no document start, the user chose Continue without protection, and no lease
     * reports from the page. SillyTavern runs without the lease for this app process; the next
     * launch asks again. An extension's own lease reporting replaces this state.
     */
    data object Unprotected : LeaseStatus
}

/** Why a page is parked (the extension's `leaseState.reason`). */
sealed interface ParkReason {
    data object Held : ParkReason
    data object Lost : ParkReason
    data object Claiming : ParkReason
    data object WaitingForReply : ParkReason
    data object LostRace : ParkReason
    data object Unreadable : ParkReason

    /** A lease file answered but isn't valid. */
    data object Damaged : ParkReason

    /** Lease writes kept failing while reads worked, or a lease-code error. */
    data object Error : ParkReason
    data object UnknownFormat : ParkReason
    data object ReloadPending : ParkReason

    /**
     * The open chat didn't load, and the page held a chat save that would have replaced the whole
     * chat with what's on screen (often just the greeting). Still holder in the lease file; only a
     * reload loads the chat again.
     */
    data object ChatNotLoaded : ParkReason

    /**
     * This page's read of a user file (an extension's settings or prompts) failed, and the page held
     * the upload that would have replaced that file, usually with the extension's defaults. Still
     * holder in the lease file; only a reload reads the file again. [ChatNotLoaded] wins when both apply.
     */
    data object FileNotLoaded : ParkReason

    /** A reason (or state) this app version doesn't know; [value] is what the page sent. */
    data class Unknown(val value: String?) : ParkReason
}

/**
 * A way out of a parked state (`leaseState.actions`), plus the app's own
 * [ContinueWithoutProtection]. [TakeOverAnyway], [TurnOffProtection] and [ContinueWithoutProtection]
 * go ahead at the user's own risk: each is a tap after a warning.
 */
enum class LeaseAction(val needsWarning: Boolean = false) {
    UseHere,
    Refresh,
    TakeOverAnyway(needsWarning = true),
    TurnOffProtection(needsWarning = true),
    TurnProtectionOn,

    /** App only: reload without the app's lease for this launch. */
    ContinueWithoutProtection(needsWarning = true)
}

/** Another page holds the lease now, or won the race for it. A page that waits its turn or can't read the lease isn't taken over. */
fun LeaseStatus.isTakenOver(): Boolean = this is LeaseStatus.Parked && reason in takenOver

private val takenOver = setOf(ParkReason.Held, ParkReason.Lost, ParkReason.LostRace)
