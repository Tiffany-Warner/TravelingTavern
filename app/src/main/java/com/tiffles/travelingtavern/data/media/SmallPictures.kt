package com.tiffles.travelingtavern.data.media

import android.content.Context
import androidx.core.graphics.scale
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pictures from SillyTavern as very small copies, to look at their colors. */
interface SmallPictures {
    /** The colors (ARGB) of a [width] x [height] copy of the picture at [url], row by row; null when it can't be loaded. */
    suspend fun colorsOf(url: String, width: Int, height: Int): IntArray?
}

/** [SmallPictures] through Coil, with the app's signed-in client. The file stays in its disk cache, for the large picture. */
class CoilSmallPictures @Inject constructor(@ApplicationContext private val context: Context) : SmallPictures {

    override suspend fun colorsOf(url: String, width: Int, height: Int): IntArray? {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(width * READ_TIMES, height * READ_TIMES)
            // Its pixels are read here.
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
        return withContext(Dispatchers.Default) {
            val small = result.image.toBitmap().scale(width, height)
            IntArray(width * height).also { small.getPixels(it, 0, width, 0, 0, width, height) }
        }
    }

    private companion object {
        /** Read a little larger first, so that every part of the picture counts in the small copy. */
        const val READ_TIMES = 2
    }
}
