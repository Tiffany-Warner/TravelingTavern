package com.tiffles.travelingtavern.data.expressions

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject

/** How reading a ZIP file ended. [Stopped]: by the caller. */
internal enum class ZipEnd { Done, Stopped, TooLarge, Unreadable }

/**
 * Reads a picked ZIP file from start to end. It is a stranger's: the sizes it states and the folders in it are never used, no file
 * gets the name it has in there, and every byte is counted as it comes out, also of the files nobody wants.
 */
internal class ZipFiles @Inject constructor(@param:ApplicationContext private val context: Context) {

    /**
     * Goes through the files in the ZIP file at [uri]. [target] gets each one's number and name, and says where its content goes
     * (null: nowhere); [onFile] is called once that is written, and false ends it.
     */
    suspend fun walk(uri: String, target: (Int, String) -> File?, onFile: suspend (Int) -> Boolean): ZipEnd = withContext(Dispatchers.IO) {
        try {
            val stream = runInterruptible { context.contentResolver.openInputStream(uri.toUri()) } ?: return@withContext ZipEnd.Unreadable
            // This character set knows every byte: a name in another one is odd then, not an error.
            stream.use { ZipInputStream(it.buffered(), Charsets.ISO_8859_1).use { zip -> walk(zip, target, onFile) } }
        } catch (e: IOException) {
            unreadable(e)
        } catch (e: IllegalArgumentException) {
            unreadable(e)
        } catch (e: SecurityException) {
            unreadable(e)
        } catch (e: UnsupportedOperationException) {
            unreadable(e)
        }
    }

    private suspend fun walk(zip: ZipInputStream, target: (Int, String) -> File?, onFile: suspend (Int) -> Boolean): ZipEnd {
        var place = 0
        var files = 0
        var left = MAX_BYTES
        while (true) {
            val entry = runInterruptible { zip.nextEntry } ?: break
            if (!entry.isDirectory && ++files > MAX_FILES || place == MAX_PLACES) return ZipEnd.TooLarge
            val file = target(place, entry.name)
            val size = file?.outputStream().use { zip.unpack(it, minOf(left, MAX_FILE_BYTES)) } ?: return ZipEnd.TooLarge
            left -= size
            if (file != null && !onFile(place)) return ZipEnd.Stopped
            place++
        }
        // A file that is no ZIP file reads as one with nothing in it.
        return if (place == 0) ZipEnd.Unreadable else ZipEnd.Done
    }

    /** Writes the file it is at to [out], and returns its size; null when that is more than [max]. */
    private suspend fun ZipInputStream.unpack(out: OutputStream?, max: Long): Long? {
        val piece = ByteArray(PIECE_BYTES)
        var size = 0L
        while (true) {
            val count = runInterruptible { read(piece) }
            if (count < 0) return size
            size += count
            if (size > max) return null
            out?.write(piece, 0, count)
        }
    }

    private fun unreadable(e: Exception): ZipEnd {
        Log.w(TAG, "Couldn't read the ZIP file: ${e.javaClass.simpleName}")
        return ZipEnd.Unreadable
    }

    internal companion object {
        private const val TAG = "ZipFiles"
        private const val PIECE_BYTES = 64 * 1024
        const val MAX_FILES = 500

        /** With the folders. */
        const val MAX_PLACES = 5_000
        const val MAX_BYTES = 300L * 1024 * 1024
        const val MAX_FILE_BYTES = 40L * 1024 * 1024
    }
}
