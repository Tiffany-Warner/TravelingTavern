package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.pictures.PhotoStore
import com.tiffles.travelingtavern.data.remote.PictureDownloader
import com.tiffles.travelingtavern.di.CacheFolder
import com.tiffles.travelingtavern.domain.repository.PhonePictureRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** [PhonePictureRepository]: each picture is loaded into the app's cache first, so one that breaks off leaves nothing behind. */
@Singleton
class PhonePictureRepositoryImpl @Inject constructor(
    private val downloader: PictureDownloader,
    private val photos: PhotoStore,
    @CacheFolder private val cache: File
) : PhonePictureRepository {

    /** One at a time: copying clears the folder of the one before. */
    private val copying = Mutex()

    override suspend fun savePhoto(path: String): Boolean = worked("save") {
        val file = withContext(Dispatchers.IO) { File.createTempFile("photo", null, cache) }
        try {
            downloader.download(path, file)
            photos.add(file, nameOf(path))
        } finally {
            file.delete()
        }
    }

    override suspend fun copy(path: String): Boolean = copying.withLock {
        worked("copy") {
            val folder = File(cache, PhotoStore.CLIPBOARD_FOLDER)
            val file = File(folder, nameOf(path))
            val loading = withContext(Dispatchers.IO) {
                folder.mkdirs()
                File.createTempFile("copy", null, cache)
            }
            try {
                downloader.download(path, loading)
                withContext(Dispatchers.IO) {
                    if (file.exists()) file.delete()
                    if (!loading.renameTo(file)) throw IOException("Can't move the picture")
                }
                photos.putOnClipboard(file)
                // Only now is the one from before off the clipboard.
                withContext(Dispatchers.IO) { folder.listFiles()?.filter { it != file }?.forEach { it.delete() } }
            } finally {
                loading.delete()
            }
        }
    }

    private fun nameOf(path: String) = path.substringAfterLast('/')

    /** Logs only the kind of error: a message can hold the path, which has the character's name in it. */
    private suspend fun worked(what: String, run: suspend () -> Unit): Boolean = try {
        run()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't $what a picture: ${e.javaClass.simpleName}")
        false
    }

    private companion object {
        const val TAG = "PhonePictures"
    }
}
