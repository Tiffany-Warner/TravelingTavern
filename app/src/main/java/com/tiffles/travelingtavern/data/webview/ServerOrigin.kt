package com.tiffles.travelingtavern.data.webview

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * True when [url] points at the same scheme, host and port as the saved server [baseUrl].
 * Anything that isn't a valid http(s) URL is never the same server.
 */
fun isSameServer(url: String, baseUrl: String): Boolean {
    val target = url.toHttpUrlOrNull() ?: return false
    val server = baseUrl.toHttpUrlOrNull() ?: return false
    return target.isSameServer(server)
}

/** True when this URL has the same scheme, host and port as [server]. */
fun HttpUrl.isSameServer(server: HttpUrl): Boolean =
    scheme == server.scheme && host.equals(server.host, ignoreCase = true) && port == server.port

/**
 * True when [url] is SillyTavern's own sign-in page (`/login`, where SillyTavern sends every
 * page while its user accounts are on and nobody is signed in) on the saved server [baseUrl].
 */
fun isSignInPage(url: String, baseUrl: String): Boolean =
    isSameServer(url = url, baseUrl = baseUrl) &&
        url.toHttpUrlOrNull()?.encodedPath?.trimEnd('/')?.endsWith(SIGN_IN_PATH) == true

private const val SIGN_IN_PATH = "/login"
