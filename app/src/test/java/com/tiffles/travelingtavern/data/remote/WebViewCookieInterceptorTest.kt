package com.tiffles.travelingtavern.data.remote

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The WebView's cookie goes only to the saved server (same scheme, host and port). */
class WebViewCookieInterceptorTest {

    private var baseUrl: String? = "http://192.0.2.1:8000"
    private var cookie: String? = "session=abc"
    private val askedFor = mutableListOf<String>()

    private val interceptor = WebViewCookieInterceptor(
        serverBaseUrl = { baseUrl },
        cookieFor = { url -> askedFor += url; cookie }
    )

    /** Runs [request] through the interceptor and returns the request it passed on. */
    private fun intercept(request: Request): Request {
        val sent = slot<Request>()
        val chain: Interceptor.Chain = mockk {
            every { request() } returns request
            every { proceed(capture(sent)) } returns mockk<Response>()
        }
        interceptor.intercept(chain)
        return sent.captured
    }

    private fun get(url: String) = Request.Builder().url(url).build()

    @Test
    fun `the saved server gets the WebView's cookie for that URL`() {
        val sent = intercept(get("http://192.0.2.1:8000/thumbnail?type=avatar&file=Bob.png"))

        assertEquals("session=abc", sent.header("Cookie"))
        assertEquals(listOf("http://192.0.2.1:8000/thumbnail?type=avatar&file=Bob.png"), askedFor)
    }

    @Test
    fun `the host is compared without case`() {
        baseUrl = "http://Desktop.tail1234.ts.net:8000"

        assertEquals("session=abc", intercept(get("http://desktop.tail1234.ts.net:8000/a.png")).header("Cookie"))
    }

    @Test
    fun `another host, port or scheme gets no cookie and the cookie isn't read`() {
        listOf("http://192.0.2.2:8000/a.png", "http://192.0.2.1:8080/a.png", "https://192.0.2.1:8000/a.png").forEach {
            assertNull(it, intercept(get(it)).header("Cookie"))
        }
        assertEquals(emptyList<String>(), askedFor)
    }

    @Test
    fun `without a saved server no cookie is added`() {
        baseUrl = null

        assertNull(intercept(get("http://192.0.2.1:8000/a.png")).header("Cookie"))
    }

    @Test
    fun `without a cookie in the WebView no header is added`() {
        cookie = null
        assertNull(intercept(get("http://192.0.2.1:8000/a.png")).header("Cookie"))

        cookie = ""
        assertNull(intercept(get("http://192.0.2.1:8000/a.png")).header("Cookie"))
    }

    @Test
    fun `a request's own cookie header is kept`() {
        val request = get("http://192.0.2.1:8000/a.png").newBuilder().header("Cookie", "own=1").build()

        assertEquals("own=1", intercept(request).header("Cookie"))
    }
}
