package com.tiffles.travelingtavern.data.remote

import android.util.Log
import android.webkit.CookieManager
import com.tiffles.travelingtavern.data.repository.ServerConfigRepositoryImpl
import com.tiffles.travelingtavern.data.session.LeaseFileRead
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

/** How the app reads the lease file: from where, with what, and what a failure counts as. */
@OptIn(ExperimentalCoroutinesApi::class)
class OkHttpLeaseFileReaderTest {

    private val requests = mutableListOf<Request>()
    private val limits = mutableListOf<Long>()
    private var code = 200
    private var body = """{"format":1,"holder":"t1.l1","epoch":3,"claimedAt":"2026-12-01T10:00:00Z","busy":false,"active":null}"""
    private var isDown = false
    private var savedServer: String? = SERVER
    private var cookies: String? = "session-cookie=abc"

    private val fakeServer = Interceptor { chain ->
        requests += chain.request()
        limits += TimeUnit.NANOSECONDS.toMillis(chain.call().timeout().timeoutNanos())
        if (isDown) throw IOException("connection refused")
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()
    }

    private val config: ServerConfigRepositoryImpl = mockk { coEvery { baseUrl() } answers { savedServer } }
    private val reader = OkHttpLeaseFileReader(OkHttpClient.Builder().addInterceptor(fakeServer).build(), config)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkStatic(Log::class, CookieManager::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { CookieManager.getInstance() } returns mockk { every { getCookie("$SERVER$PATH") } answers { cookies } }
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class, CookieManager::class)
        Dispatchers.resetMain()
    }

    @Test
    fun `reads the lease file itself, never a cached copy, with the page's cookies and its own limit`() = runTest {
        assertEquals(LeaseFileRead.Found(holder = "t1.l1", epoch = 3), reader.read(SERVER, 2.seconds))

        val request = requests.single()
        assertEquals("$SERVER$PATH", request.url.toString())
        assertEquals("no-cache", request.header("Cache-Control"))
        assertEquals("session-cookie=abc", request.header("Cookie"))
        assertEquals(2_000L, limits.single())
    }

    @Test
    fun `without cookies none are sent`() = runTest {
        cookies = null

        reader.read(SERVER, 2.seconds)

        assertNull(requests.single().header("Cookie"))
    }

    @Test
    fun `any other server, or none saved, is never asked and counts as unreadable`() = runTest {
        assertEquals(LeaseFileRead.Unreadable, reader.read("http://192.0.2.9:8000", 2.seconds))
        savedServer = null
        assertEquals(LeaseFileRead.Unreadable, reader.read(SERVER, 2.seconds))

        assertEquals(0, requests.size)
    }

    @Test
    fun `a connection that fails, or an error answer, is unreadable and never missing`() = runTest {
        isDown = true
        assertEquals(LeaseFileRead.Unreadable, reader.read(SERVER, 2.seconds))
        isDown = false
        code = 500
        assertEquals(LeaseFileRead.Unreadable, reader.read(SERVER, 2.seconds))
    }

    private companion object {
        const val SERVER = "http://192.0.2.1:8000"
        const val PATH = "/user/files/tt-session-lease.json"
    }
}
