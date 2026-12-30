package com.tiffles.travelingtavern.data.media

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Rect
import androidx.core.graphics.scale
import androidx.core.net.toUri
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Makes the files of a chat's background. */
interface BackgroundPictures {
    /**
     * Saves the whole picture at [uri] (a content or file URI, or an address on the server) in [file], without what the camera noted in it,
     * and returns its width divided by its height. Throws [UnreadablePicture] when it can't be read, another [IOException] when it can't be saved.
     */
    suspend fun copy(uri: String, file: File): Float

    /**
     * Saves the [crop] part of the picture in [original] in [file], and returns how bright its lightest parts are, from 0 to 1.
     * Throws as [copy] does.
     */
    suspend fun cut(original: File, crop: PhotoCrop, file: File): Float
}

/** The picture can't be read, whatever the reason. */
class UnreadablePicture(cause: Throwable? = null) : IOException(cause)

/** [BackgroundPictures] as JPEG files. The first frame of a picture that moves. Call it off the main thread. */
class JpegBackgroundPictures @Inject constructor(@ApplicationContext private val context: Context) : BackgroundPictures {

    override suspend fun copy(uri: String, file: File): Float {
        val bitmap = if (uri.toUri().scheme in SERVER) load(uri) else decode(uri, PhotoCrop.Full, ORIGINAL_EDGE)
        val aspect = bitmap.width.toFloat() / bitmap.height
        save(bitmap, file)
        return aspect
    }

    override suspend fun cut(original: File, crop: PhotoCrop, file: File): Float {
        val bitmap = decode("${ContentResolver.SCHEME_FILE}://${original.path}", crop, SHOWN_EDGE)
        save(bitmap, file)
        return brightness(bitmap)
    }

    /** Text can stand anywhere on the picture, so its lighter parts count, but not a single lamp or star. */
    private fun brightness(bitmap: Bitmap): Float {
        val small = bitmap.scale(SAMPLES_WIDE, SAMPLES_HIGH)
        val pixels = IntArray(SAMPLES_WIDE * SAMPLES_HIGH)
        small.getPixels(pixels, 0, SAMPLES_WIDE, 0, 0, SAMPLES_WIDE, SAMPLES_HIGH)
        val sorted = pixels.map { (0.299f * Color.red(it) + 0.587f * Color.green(it) + 0.114f * Color.blue(it)) / 255 }.sorted()
        return sorted[(sorted.size * LIGHTER_THAN).toInt()].coerceIn(0f, 1f)
    }

    /** With the app's signed-in client, or from what it keeps of the server's pictures. */
    private suspend fun load(url: String): Bitmap {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(ORIGINAL_EDGE, ORIGINAL_EDGE)
            .scale(Scale.FIT)
            .precision(Precision.INEXACT)
            // Its pixels are written to a file.
            .allowHardware(false)
            .build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: throw UnreadablePicture()
        return result.image.toBitmap()
    }

    private fun decode(uri: String, crop: PhotoCrop, maxEdge: Int): Bitmap = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri.toUri())) { decoder, info, _ ->
            if (PictureShape.Expression.isTooLarge(info.size.width, info.size.height)) throw TooManyPixels()
            val region = RegionCrop.of(info.size.width, info.size.height, crop, maxEdge)
            decoder.setTargetSize(region.scaledWidth, region.scaledHeight)
            decoder.crop = Rect(region.left, region.top, region.right, region.bottom)
            // A hardware bitmap can't be compressed.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } catch (e: IOException) {
        throw UnreadablePicture(e)
    } catch (e: IllegalArgumentException) {
        throw UnreadablePicture(e)
    } catch (e: SecurityException) {
        throw UnreadablePicture(e)
    }

    private fun save(bitmap: Bitmap, file: File) {
        val isSaved = file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        if (!isSaved) throw IOException("Not written")
    }

    private companion object {
        val SERVER = setOf("http", "https")

        /** Enough for a part of a wide photo to fill a phone's screen. */
        const val ORIGINAL_EDGE = 4096

        /** As tall as the largest phone screens. */
        const val SHOWN_EDGE = 3200
        const val QUALITY = 92

        const val SAMPLES_WIDE = 24
        const val SAMPLES_HIGH = 48
        const val LIGHTER_THAN = 0.9f
    }
}
