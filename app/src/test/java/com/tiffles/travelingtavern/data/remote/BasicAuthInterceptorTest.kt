package com.tiffles.travelingtavern.data.remote

import com.tiffles.travelingtavern.data.repository.ServerConfigRepositoryImpl
import com.tiffles.travelingtavern.data.settings.ServerCredentials
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import okhttp3.Credentials
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

/** Basic auth only for the configured server, and credentials decrypted only for it. */
class BasicAuthInterceptorTest {

    private val repository: ServerConfigRepositoryImpl = mockk {
        coEvery { baseUrl() } returns "http://192.0.2.1:8000"
        coEvery { credentials() } returns ServerCredentials("user", "pass")
    }
    private val interceptor = BasicAuthInterceptor(repository)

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

    /** The `user:password` a server reading the header as UTF-8 gets. */
    private fun decodeBasic(header: String) =
        String(Base64.getDecoder().decode(header.removePrefix("Basic ")), Charsets.UTF_8)

    @Test
    fun `requests to the configured server get basic auth`() {
        val sent = intercept(get("http://192.0.2.1:8000/api/ping"))

        assertEquals(Credentials.basic("user", "pass"), sent.header("Authorization"))
    }

    @Test
    fun `a non-ASCII login is sent as UTF-8, as SillyTavern decodes it`() {
        coEvery { repository.credentials() } returns ServerCredentials("üser", "pässwort✓")

        val header = intercept(get("http://192.0.2.1:8000/")).header("Authorization").orEmpty()

        assertEquals("üser:pässwort✓", decodeBasic(header))
    }

    @Test
    fun `other hosts get no auth and the credentials are never read`() {
        val sent = intercept(get("http://192.0.2.2:8000/image.png"))

        assertNull(sent.header("Authorization"))
        coVerify(exactly = 0) { repository.credentials() }
    }

    @Test
    fun `another port or scheme on the same host counts as another server`() {
        assertNull(intercept(get("http://192.0.2.1:8080/")).header("Authorization"))
        assertNull(intercept(get("https://192.0.2.1:8000/")).header("Authorization"))
        coVerify(exactly = 0) { repository.credentials() }
    }

    @Test
    fun `an Authorization header already set is left alone`() {
        val request = Request.Builder().url("http://192.0.2.1:8000/").header("Authorization", "Basic test").build()

        assertEquals("Basic test", intercept(request).header("Authorization"))
        coVerify(exactly = 0) { repository.baseUrl() }
        coVerify(exactly = 0) { repository.credentials() }
    }

    @Test
    fun `no saved credentials means no auth`() {
        coEvery { repository.credentials() } returns null

        assertNull(intercept(get("http://192.0.2.1:8000/")).header("Authorization"))
    }

    @Test
    fun `a connection test request never gets the saved login`() {
        val request = Request.Builder()
            .url("http://192.0.2.1:8000/")
            .tag(SkipSavedAuth::class.java, SkipSavedAuth)
            .build()

        assertNull(intercept(request).header("Authorization"))
        coVerify(exactly = 0) { repository.credentials() }
    }
}
