package com.tiffles.travelingtavern.data.remote

import com.tiffles.travelingtavern.data.voice.SampleDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * [SampleDownloader] straight from the phone, over https only: the address is a public one from the service's list. It
 * goes without the saved login and without cookies.
 */
class OkHttpSampleDownloader @Inject constructor(sharedClient: OkHttpClient) : SampleDownloader {

    private val client: OkHttpClient = sharedClient.newBuilder()
        .callTimeout(LIMIT.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        .followSslRedirects(false)
        .build()

    override suspend fun download(url: String, file: File) {
        val address = url.toHttpUrlOrNull()?.takeIf { it.isHttps } ?: throw IOException("Not an https address")
        val request = Request.Builder().url(address).tag(SkipSavedAuth::class.java, SkipSavedAuth).build()
        runInterruptible(Dispatchers.IO) {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val sound = response.body?.source() ?: throw IOException("Empty")
                if (sound.request(MAX_BYTES + 1)) throw IOException("Too big")
                file.outputStream().use { sound.buffer.copyTo(it) }
            }
        }
    }

    private companion object {
        val LIMIT = 30.seconds
        const val MAX_BYTES = 8_000_000L
    }
}
