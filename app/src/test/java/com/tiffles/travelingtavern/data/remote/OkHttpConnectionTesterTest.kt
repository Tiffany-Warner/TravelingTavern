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

/** The login typed on Connect reaches the server as SillyTavern decodes it. */
class OkHttpConnectionTesterTest {

    /** Answers every request as SillyTavern's page would, keeping the Authorization header it got. */
    private var sentAuth: String? = null
    private val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
            sentAuth = chain.request().header("Authorization")
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("<title>SillyTavern</title>".toResponseBody())
                .build()
        }
        .build()

    @Test
    fun `a non-ASCII login is sent as UTF-8`() = runTest {
        val result = OkHttpConnectionTester(client).test("http://192.0.2.1:8000", "üser", "pässwort✓")

        assertEquals(ConnectionResult.Success, result)
        val decoded = String(Base64.getDecoder().decode(sentAuth.orEmpty().removePrefix("Basic ")), Charsets.UTF_8)
        assertEquals("üser:pässwort✓", decoded)
    }
}
