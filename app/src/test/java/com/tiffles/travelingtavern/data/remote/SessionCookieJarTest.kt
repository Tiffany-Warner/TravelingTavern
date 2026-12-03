package com.tiffles.travelingtavern.data.remote

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionCookieJarTest {

    private val server = "http://192.0.2.1:8000/".toHttpUrl()
    private val jar = SessionCookieJar()

    private fun cookie(name: String, value: String, host: String = "192.0.2.1", expiresAt: Long? = null) =
        Cookie.Builder().name(name).value(value).hostOnlyDomain(host).path("/")
            .apply { if (expiresAt != null) expiresAt(expiresAt) }
            .build()

    @Test
    fun `a cookie set by a response goes back to the same server`() {
        jar.saveFromResponse(server, listOf(cookie("session", "a")))

        assertEquals(listOf("a"), jar.loadForRequest(server.resolve("/login")!!).map { it.value })
    }

    @Test
    fun `a newer cookie with the same name replaces the old one`() {
        jar.saveFromResponse(server, listOf(cookie("session", "a")))
        jar.saveFromResponse(server, listOf(cookie("session", "b")))

        assertEquals(listOf("b"), jar.loadForRequest(server).map { it.value })
    }

    @Test
    fun `cookies never go to another host, and expired ones are dropped`() {
        jar.saveFromResponse(server, listOf(cookie("session", "a"), cookie("old", "x", expiresAt = 1L)))

        assertTrue(jar.loadForRequest("http://192.0.2.2:8000/".toHttpUrl()).isEmpty())
        assertEquals(listOf("session"), jar.loadForRequest(server).map { it.name })
    }
}
