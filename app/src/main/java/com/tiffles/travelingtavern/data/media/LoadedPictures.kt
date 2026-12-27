package com.tiffles.travelingtavern.data.media

import android.content.Context
import coil3.SingletonImageLoader
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** The pictures the phone keeps so that they aren't loaded again. */
interface LoadedPictures {
    /** Drops the picture that was loaded from [url]. */
    suspend fun forget(url: String)
}

/** [LoadedPictures] in the caches of Coil, which keeps each picture under its address. */
class CoilLoadedPictures @Inject constructor(@ApplicationContext private val context: Context) : LoadedPictures {

    override suspend fun forget(url: String) {
        val loader = SingletonImageLoader.get(context)
        // One for each size it was shown in.
        loader.memoryCache?.let { cache -> cache.keys.filter { it.key == url }.forEach(cache::remove) }
        withContext(Dispatchers.IO) { loader.diskCache?.remove(url) }
    }
}
