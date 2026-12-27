package com.tiffles.travelingtavern.data.pictures

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URLConnection
import javax.inject.Inject

/** [PhotoStore] with MediaStore, which needs no permission for the app's own photos, and a [FileProvider]. */
class AndroidPhotoStore @Inject constructor(@ApplicationContext private val context: Context) : PhotoStore {

    override suspend fun add(file: File, name: String) = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val photo = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, URLConnection.guessContentTypeFromName(name) ?: "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$ALBUM")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), photo)
            ?: throw IOException("No room among the photos")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("Can't write the photo")
            out.use { file.inputStream().use { picture -> picture.copyTo(it) } }
            // Until now no other app sees it.
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        Unit
    }

    /** Android lets the app that pastes it read this one file. */
    override suspend fun putOnClipboard(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.copied", file)
        val clip = withContext(Dispatchers.IO) { ClipData.newUri(context.contentResolver, null, uri) }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }

    private companion object {
        const val ALBUM = "TravelingTavern"
    }
}
