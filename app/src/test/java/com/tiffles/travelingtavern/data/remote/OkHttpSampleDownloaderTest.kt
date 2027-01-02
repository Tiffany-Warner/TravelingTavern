package com.tiffles.travelingtavern.data.remote

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class OkHttpSampleDownloaderTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val requests = mutableListOf<Request>()
    private var code = 200
    private var body = "sound".toByteArray()

    private val downloader = OkHttpSampleDownloader(
        OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()
        }.build()
    )

    private fun download(url: String) = runBlocking { folder.newFile().also { downloader.download(url, it) } }

    @Test
    fun `saves the sound, without the saved login`() {
        assertEquals("sound", download("https://samples.example/a.mp3").readText())
        assertNotNull(requests.single().tag(SkipSavedAuth::class.java))
    }

    @Test
    fun `a sample is loaded only over https, and an error or a huge answer fails`() {
        assertTrue(runCatching { download("http://samples.example/a.mp3") }.exceptionOrNull() is IOException)
        assertTrue(runCatching { download("not an address") }.exceptionOrNull() is IOException)
        assertEquals(0, requests.size)
        code = 404
        assertTrue(runCatching { download("https://samples.example/a.mp3") }.exceptionOrNull() is IOException)
        code = 200
        body = ByteArray(8_000_001)
        assertTrue(runCatching { download("https://samples.example/a.mp3") }.exceptionOrNull() is IOException)
    }
}
