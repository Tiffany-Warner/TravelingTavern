package com.tiffles.travelingtavern.data.remote

import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.junit.Assert.assertFalse

/** The login typed on Connect reaches the server as SillyTavern decodes it, and its answers are told apart. */
class OkHttpConnectionTesterTest {

    /** The status code every request is answered with; 200 serves SillyTavern's page. */
    private var answerCode = 200
    private var sentAuth: String? = null
    private val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
            sentAuth = chain.request().header("Authorization")
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(answerCode)
                .message("Status")
                .body(PAGE.toResponseBody())
                .build()
        }
        .build()

    @Test
    fun `a 429 with a login is too many attempts`() = runTest {
        answerCode = 429

        val result = OkHttpConnectionTester(client).test("http://192.0.2.1:8000", "user", "pass")

        assertEquals(ConnectionResult.TooManyAttempts, result)
    }

    @Test
    fun `a non-ASCII login is sent as UTF-8`() = runTest {
        val result = OkHttpConnectionTester(client).test("http://192.0.2.1:8000", "üser", "pässwort✓")

        assertEquals(ConnectionResult.Success, result)
        val decoded = String(Base64.getDecoder().decode(sentAuth.orEmpty().removePrefix("Basic ")), Charsets.UTF_8)
        assertEquals("üser:pässwort✓", decoded)
    }

    @Test
    fun `a phone SillyTavern refuses and a server error are told apart from another site`() = runTest {
        answerCode = 403
        assertEquals(ConnectionResult.Refused, OkHttpConnectionTester(client).test("http://192.0.2.1:8000", null, null))

        answerCode = 502
        assertEquals(ConnectionResult.ServerError(502), OkHttpConnectionTester(client).test("http://192.0.2.1:8000", null, null))

        answerCode = 404
        assertEquals(ConnectionResult.NotSillyTavern, OkHttpConnectionTester(client).test("http://192.0.2.1:8000", null, null))
    }

    @Test
    fun `an address that leads to another server names it, and no login goes there`() = runTest {
        TinyServer { "HTTP/1.1 200 OK\r\n" to PAGE }.use { target ->
            TinyServer { "HTTP/1.1 301 Moved\r\nLocation: ${target.url}/\r\n" to "" }.use { typed ->
                val result = OkHttpConnectionTester(OkHttpClient()).test(typed.url, "user", "pass")

                assertEquals(ConnectionResult.Moved(target.url), result)
                assertFalse(target.requests.single().contains("Authorization", ignoreCase = true))
            }
        }
    }

    @Test
    fun `SillyTavern's redirect to its sign-in page stays the same server`() = runTest {
        val answer = { request: String ->
            if (request.startsWith("GET /login")) "HTTP/1.1 200 OK\r\n" to PAGE else "HTTP/1.1 302 Found\r\nLocation: /login\r\n" to ""
        }
        TinyServer(answer).use { server ->
            assertEquals(ConnectionResult.Success, OkHttpConnectionTester(OkHttpClient()).test(server.url, null, null))
        }
    }

    /** A real server on this computer, as OkHttp follows redirects only over a real connection. [answer]: a request's text to the head and body of its answer. */
    private class TinyServer(private val answer: (String) -> Pair<String, String>) : AutoCloseable {
        private val socket = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        val url = "http://127.0.0.1:${socket.localPort}"
        val requests = CopyOnWriteArrayList<String>()

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) runCatching { socket.accept().use(::serve) }
            }
        }

        private fun serve(connection: Socket) {
            val request = connection.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.joinToString("\n")
            requests += request
            val (head, body) = answer(request)
            connection.getOutputStream().write("${head}Content-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray())
        }

        override fun close() = socket.close()
    }

    private companion object {
        const val PAGE = "<title>SillyTavern</title>"
    }
}
