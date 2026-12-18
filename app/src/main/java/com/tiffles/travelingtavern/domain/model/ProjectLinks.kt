package com.tiffles.travelingtavern.domain.model

/** Public addresses and names for the desktop extension and the app. */
object ProjectLinks {
    /** What SillyTavern's Install extension takes; installs into [EXTENSION_FOLDER]. */
    const val EXTENSION_REPO_URL = "https://github.com/Tiffany-Warner/TravelingTavern-Extension"

    /** The extension's folder in SillyTavern, the name the update call takes. */
    const val EXTENSION_FOLDER = "TravelingTavern-Extension"

    /** The app's source code (AGPL-3.0-only), linked from the licenses screen. */
    const val APP_SOURCE_URL = "https://github.com/Tiffany-Warner/TravelingTavern"

    /** Where app releases are published. */
    const val APP_RELEASES_URL = "https://github.com/Tiffany-Warner/TravelingTavern/releases"

    /** Where to report a problem, e.g. protection that keeps having to be turned off. */
    const val APP_ISSUES_URL = "https://github.com/Tiffany-Warner/TravelingTavern/issues"
}
