package com.tiffles.travelingtavern.data.remote

import android.webkit.CookieManager
import com.tiffles.travelingtavern.data.repository.ServerConfigRepositoryImpl
import com.tiffles.travelingtavern.data.webview.isSameServer
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Adds the WebView's cookies (SillyTavern's sign-in session, with its user accounts on) to
 * requests for the saved server, so pictures load for the signed-in account.
 *
 * Meant as a **network** interceptor: OkHttp runs it for every hop of a redirect, so a hop to
 * another server never gets the cookie. A request that already has a `Cookie` header keeps it.
 * Logs nothing.
 */
@Singleton
class WebViewCookieInterceptor internal constructor(
    private val serverBaseUrl: () -> String?,
    private val cookieFor: (url: String) -> String?
) : Interceptor {

    /**
     * Runs on an OkHttp dispatcher thread. `CookieManager.getCookie` returns synchronously; the
     * docs name no thread for it, and WebView answers it from its own cookie thread, so the main
     * thread isn't needed (it would have to wait for every picture).
     */
    @Inject
    constructor(repository: ServerConfigRepositoryImpl) : this(
        serverBaseUrl = { runBlocking { repository.baseUrl() } },
        // WebView can be missing or updating; a picture then loads without the cookie instead of crashing.
        cookieFor = { url ->
            try {
                CookieManager.getInstance().getCookie(url)
            } catch (e: RuntimeException) {
                null
            }
        }
    )

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.header(COOKIE) != null) return chain.proceed(request)
        val server = serverBaseUrl()?.toHttpUrlOrNull()
        if (server == null || !request.url.isSameServer(server)) return chain.proceed(request)
        val cookies = cookieFor(request.url.toString())
        if (cookies.isNullOrEmpty()) return chain.proceed(request)
        return chain.proceed(request.newBuilder().header(COOKIE, cookies).build())
    }

    private companion object {
        const val COOKIE = "Cookie"
    }
}
