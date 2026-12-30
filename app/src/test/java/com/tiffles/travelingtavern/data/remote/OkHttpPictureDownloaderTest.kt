package com.tiffles.travelingtavern.data.remote

import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class OkHttpPictureDownloaderTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val requests = mutableListOf<Request>()
    private var code = 200
    private var type = "image/png"
    private var body = "picture".toByteArray()
    private val server = MutableStateFlow<ServerConfig?>(ServerConfig("http://192.0.2.1:8000", username = null, hasPassword = false))
    private val servers: ServerConfigRepository = mockk { every { observe() } returns server }

    private val downloader = OkHttpPictureDownloader(
        OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody(type.toMediaType())).build()
        }.build(),
        servers
    )

    private fun download(path: String = "/user/images/Kai/one two.png") = runBlocking { folder.newFile().also { downloader.download(path, it) } }

    private fun assertFails(path: String = "/user/images/Kai/one.png") =
        assertTrue(runCatching { download(path) }.exceptionOrNull() is IOException)

    @Test
    fun `saves the picture from the saved server`() {
        assertEquals("picture", download().readText())
        assertEquals("http://192.0.2.1:8000/user/images/Kai/one%20two.png", requests.single().url.toString())
    }

    @Test
    fun `an error, a login page in the picture's place and a huge file fail`() {
        code = 404
        assertFails()
        code = 200
        type = "text/html"
        assertFails()
        type = "image/png"
        body = ByteArray(40_000_001)
        assertFails()
        assertEquals(3, requests.size)
    }

    @Test
    fun `without a server, or outside SillyTavern's images, nothing is asked for`() {
        assertFails("/user/files/tt-voice-1.mp3")
        assertFails("/user/images/../secrets.json")
        server.value = null
        assertFails()
        assertEquals(0, requests.size)
    }
}
