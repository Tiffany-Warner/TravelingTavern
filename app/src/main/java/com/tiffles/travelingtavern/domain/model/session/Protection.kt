package com.tiffles.travelingtavern.domain.model.session

/** The desktop extension as the lease's `leaseInfo` reports it (A8), compared with the app's own lease version. */
enum class ExtensionState {
    /** No extension reported (`extensionLeaseVersion` null). */
    NotInstalled,

    /** The extension's lease version is older than the app's: offer Update. */
    UpdateAvailable,

    /** The extension's lease version is newer than the app's: the app is the outdated side. */
    AppUpdateNeeded,

    /** Same lease version. */
    Installed
}

/**
 * Overwrite protection as the current load's `leaseInfo` reports it (A8). [extensionVersion]: the
 * extension's own version ("0.2.0"), null when none is installed or it wasn't reported.
 * [untestedServer]: SillyTavern [stVersion] (null if it couldn't be read) isn't in the lease's
 * tested list.
 */
data class Protection(
    val extension: ExtensionState,
    val extensionVersion: String?,
    val untestedServer: Boolean,
    val stVersion: String?
)

/** The Overwrite protection status on the Settings row and its page (1.8b S7), first match wins. */
sealed interface ProtectionStatus {
    /**
     * This phone runs without the lease. [untilRestart]: Continue without protection (this
     * launch); else Turn off protection, which the banner turns back on.
     */
    data class Off(val untilRestart: Boolean) : ProtectionStatus

    /** Not known yet: no `leaseInfo`, or the bridge isn't ready. */
    data object Checking : ProtectionStatus

    /** Known from this load's `leaseInfo`. */
    data class Known(val protection: Protection) : ProtectionStatus
}

/** How an extension install, update (A8) or uninstall (1.8b S9) from the app ended. */
enum class ExtensionOutcome {
    /** Installed; the page was reloaded with a cleared cache. */
    Installed,

    /** `409`: already installed, so Update is offered instead. */
    AlreadyInstalled,

    /** It was behind and has pulled; the page was reloaded with a cleared cache. */
    Updated,

    /** Nothing to pull; no reload. */
    UpToDate,

    /** Install failed (or no answer): the user installs it from the repo address. */
    InstallFailed,

    /** Update failed: `404` (not in the user's folder, installed for all users, extensions off) or another error. */
    UpdateFailed,

    /** `200`: uninstalled; the one-time prompt was marked shown and the page reloaded with a cleared cache. */
    Uninstalled,

    /** `404`: not in this user's extensions folder (installed for all users, or already gone); no reload. */
    UninstallNotFound,

    /** `403`, any other failure or no answer: it may be partly removed; no reload. */
    UninstallFailed,

    /** Refused by the lease pre-check (A4); its own handling (scrim, loading message) applies. */
    Refused
}

/** Public addresses and names for the desktop extension and the app (A8). */
object ProjectLinks {
    /** What SillyTavern's Install extension takes; installs into [EXTENSION_FOLDER]. */
    const val EXTENSION_REPO_URL = "https://github.com/Tiffany-Warner/TravelingTavern-Extension"

    /** The extension's folder in SillyTavern (E11 Names), the name the update call takes. */
    const val EXTENSION_FOLDER = "TravelingTavern-Extension"

    /** The app's source code (AGPL-3.0-only), linked from the licenses screen (1.8). */
    const val APP_SOURCE_URL = "https://github.com/Tiffany-Warner/TravelingTavern"

    /** Where app releases are published (none before 1.0.0). */
    const val APP_RELEASES_URL = "https://github.com/Tiffany-Warner/TravelingTavern/releases"

    /** Where to report a problem, e.g. protection that keeps having to be turned off (A3). */
    const val APP_ISSUES_URL = "https://github.com/Tiffany-Warner/TravelingTavern/issues"
}
