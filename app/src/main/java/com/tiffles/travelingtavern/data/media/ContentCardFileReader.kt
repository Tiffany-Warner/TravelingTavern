package com.tiffles.travelingtavern.data.media

import android.content.Context
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** [CardFileReader] for content URIs. Logs the kind of error only: its text can hold the file's name. */
class ContentCardFileReader @Inject constructor(
    @param:ApplicationContext private val context: Context
) : CardFileReader {

    override suspend fun describe(uri: String): CardFile? = withContext(Dispatchers.IO) {
        orNull {
            runInterruptible {
                context.contentResolver.query(uri.toUri(), COLUMNS, null, null, null)?.use { row ->
                    if (!row.moveToFirst()) return@use null
                    val name = row.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let(row::getString)
                    val size = row.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !row.isNull(it) }?.let(row::getLong)
                    CardFile(name.orEmpty(), size)
                }
            }
        }
    }

    override suspend fun read(uri: String, pieceSize: Int, onPiece: suspend (ByteArray) -> Boolean): Boolean =
        withContext(Dispatchers.IO) {
            val stream = orNull { runInterruptible { context.contentResolver.openInputStream(uri.toUri()) } } ?: return@withContext false
            stream.use { input ->
                while (true) {
                    val piece = orNull { runInterruptible { input.readPiece(pieceSize) } } ?: return@withContext false
                    if (piece.isEmpty() || !onPiece(piece)) return@withContext true
                }
                @Suppress("UNREACHABLE_CODE") // The compiler needs a value after the loop.
                true
            }
        }

    /** The next [size] bytes, fewer only at the end of the file. */
    private fun InputStream.readPiece(size: Int): ByteArray {
        val piece = ByteArray(size)
        var filled = 0
        while (filled < size) {
            val count = read(piece, filled, size - filled)
            if (count < 0) break
            filled += count
        }
        return if (filled == size) piece else piece.copyOf(filled)
    }

    /** The errors an app that offers files can answer with. */
    private inline fun <T> orNull(action: () -> T?): T? = try {
        action()
    } catch (e: IOException) {
        unreadable(e)
    } catch (e: SecurityException) {
        unreadable(e)
    } catch (e: IllegalArgumentException) {
        unreadable(e)
    } catch (e: UnsupportedOperationException) {
        unreadable(e)
    }

    private fun unreadable(e: Exception): Nothing? {
        Log.w(TAG, "Couldn't read the picked file: ${e.javaClass.simpleName}")
        return null
    }

    private companion object {
        const val TAG = "CardFileReader"
        val COLUMNS = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    }
}
