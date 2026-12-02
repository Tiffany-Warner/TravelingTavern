package com.tiffles.travelingtavern.data.session

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus

/**
 * The Overwrite protection row from the current load's `leaseInfo` (A8), or null while it isn't
 * known. Known only once the bridge is ready (SillyTavern's `APP_READY`, D37): the extension
 * announces itself while SillyTavern loads its extensions, which finishes before `APP_READY`, so
 * an earlier `leaseInfo` with no extension may just mean "not loaded yet".
 */
internal fun toProtection(
    info: BridgeMessage.LeaseInfo?,
    bridgeReady: Boolean,
    appLeaseVersion: Int
): Protection? {
    if (info == null || !bridgeReady) return null
    val extensionVersion = info.extensionLeaseVersion
    val extension = when {
        extensionVersion == null -> ExtensionState.NotInstalled
        extensionVersion < appLeaseVersion -> ExtensionState.UpdateAvailable
        extensionVersion > appLeaseVersion -> ExtensionState.AppUpdateNeeded
        else -> ExtensionState.Installed
    }
    return Protection(
        extension = extension,
        extensionVersion = info.extensionVersion,
        untestedServer = info.untestedServer,
        stVersion = info.stVersion
    )
}

/**
 * The Overwrite protection status (1.8b S7). Off on this phone wins over everything, even over
 * not known yet: Continue without protection loads SillyTavern without the lease, so no
 * `leaseInfo` ever comes.
 */
internal fun toProtectionStatus(protection: Protection?, status: LeaseStatus, unprotected: Boolean): ProtectionStatus =
    when {
        // Turned off in the page wins over Continue without protection, like the banners (LeaseGuardViewModel).
        status == LeaseStatus.Off -> ProtectionStatus.Off(untilRestart = false)
        unprotected -> ProtectionStatus.Off(untilRestart = true)
        protection == null -> ProtectionStatus.Checking
        else -> ProtectionStatus.Known(protection)
    }

/**
 * The one-time extension dialog is due (A8): never shown before, no extension reported on a page
 * that holds the lease, and not running without protection. Never over the parked scrim, the
 * "Restart TravelingTavern" state or Continue without protection, and never before connecting
 * (those all lack a holder page).
 */
internal fun isExtensionPromptDue(
    protection: Protection?,
    status: LeaseStatus,
    unprotected: Boolean,
    shown: Boolean
): Boolean = !shown && !unprotected && status is LeaseStatus.Holder &&
    protection?.extension == ExtensionState.NotInstalled
