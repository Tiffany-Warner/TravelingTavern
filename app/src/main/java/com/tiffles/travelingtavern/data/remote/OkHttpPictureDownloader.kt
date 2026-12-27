package com.tiffles.travelingtavern.data.remote

import com.tiffles.travelingtavern.data.bridge.mappers.pictureUrl
import com.tiffles.travelingtavern.di.ImageClient
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** [PictureDownloader] with the app's own signed-in client, from the saved server only. */
class OkHttpPictureDownloader @Inject constructor(
    @ImageClient sharedClient: OkHttpClient,
    private val servers: ServerConfigRepository
) : PictureDownloader {

    private val client: OkHttpClient = sharedClient.newBuilder().callTimeout(LIMIT.inWholeMilliseconds, TimeUnit.MILLISECONDS).build()

    override suspend fun download(path: String, file: File) {
        val url = servers.observe().first()?.let { pictureUrl(it.baseUrl, path) } ?: throw IOException("No address")
        val request = Request.Builder().url(url).build()
        runInterruptible(Dispatchers.IO) {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("Empty")
                // A login page instead of the picture.
                if (body.contentType()?.type != "image") throw IOException("Not a picture")
                val picture = body.source()
                if (picture.request(MAX_BYTES + 1)) throw IOException("Too big")
                file.outputStream().use { picture.buffer.copyTo(it) }
            }
        }
    }

    private companion object {
        val LIMIT = 60.seconds
        const val MAX_BYTES = 40_000_000L
    }
}
