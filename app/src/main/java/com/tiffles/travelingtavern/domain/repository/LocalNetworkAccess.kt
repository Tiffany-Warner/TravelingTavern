package com.tiffles.travelingtavern.domain.repository

/** Android 17 and later let an app reach the phone's own network (home Wi-Fi) only with a permission. */
interface LocalNetworkAccess {
    /** Whether [baseUrl] is on the phone's own network and the permission for it is still missing. */
    suspend fun isMissingFor(baseUrl: String): Boolean
}
