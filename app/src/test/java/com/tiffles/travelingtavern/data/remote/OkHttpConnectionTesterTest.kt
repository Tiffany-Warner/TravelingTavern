package com.tiffles.travelingtavern.data.remote

import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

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
                .body("<title>SillyTavern</title>".toResponseBody())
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
}
