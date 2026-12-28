package com.tiffles.travelingtavern.data.expressions

import android.content.Context
import android.graphics.ImageDecoder
import android.util.Log
import androidx.core.net.toUri
import coil3.SingletonImageLoader
import dagger.hilt.android.qualifiers.ApplicationContext
import com.tiffles.travelingtavern.data.media.PictureShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

/** Tells pictures that move from stills. */
interface MovingPictures {

    /** `gif` or `webp` when the picture at [uri] (a content or file URI) is one that moves; null for a still, or one that can't be read. */
    suspend fun typeOf(uri: String): String?

    /** Whether the picture that was shown from the address [url] moves; false when the phone doesn't have it any more. */
    suspend fun isLoadedOneMoving(url: String): Boolean
}

/** [MovingPictures] with Android's own decoder, and Coil's files for those that were shown. Logs the kind of error only. */
class ImageDecoderMovingPictures @Inject constructor(@param:ApplicationContext private val context: Context) : MovingPictures {

    override suspend fun typeOf(uri: String): String? = withContext(Dispatchers.IO) {
        typeIn { ImageDecoder.createSource(context.contentResolver, uri.toUri()) }
    }

    override suspend fun isLoadedOneMoving(url: String): Boolean = withContext(Dispatchers.IO) {
        SingletonImageLoader.get(context).diskCache?.openSnapshot(url)?.use { file ->
            typeIn { ImageDecoder.createSource(file.data.toFile()) }
        } != null
    }

    private fun typeIn(source: () -> ImageDecoder.Source): String? = try {
        var type: String? = null
        ImageDecoder.decodeDrawable(source()) { decoder, info, _ ->
            // Known from its head: nothing more is decoded.
            if (!info.isAnimated || PictureShape.Expression.isTooLarge(info.size.width, info.size.height)) throw NotMoving()
            type = MOVING_TYPES[info.mimeType]
            // Only what it is counts here, not the picture.
            decoder.setTargetSize(1, 1)
        }
        type
    } catch (_: NotMoving) {
        null
    } catch (e: IOException) {
        unreadable(e)
    } catch (e: IllegalArgumentException) {
        unreadable(e)
    } catch (e: SecurityException) {
        unreadable(e)
    }

    private fun unreadable(e: Exception): String? {
        Log.w(TAG, "Couldn't look at a picture: ${e.javaClass.simpleName}")
        return null
    }

    /** Ends the decoding early; no problem. */
    private class NotMoving : IOException()

    private companion object {
        const val TAG = "MovingPictures"
        val MOVING_TYPES = mapOf("image/gif" to "gif", "image/webp" to "webp")
    }
}
