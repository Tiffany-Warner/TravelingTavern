package com.tiffles.travelingtavern.data.voice

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.delay
import java.io.Closeable
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Hands a recording to a speech recognizer bit by bit. One that gets a long recording all at once reads faster than it
 * understands and gives up (Google's, after 30 to 45 seconds of it), since it is made for a microphone.
 */
internal class RecordingPipe : Closeable {
    private val ends = ParcelFileDescriptor.createPipe()

    /** The end for the recognizer. */
    val reader: ParcelFileDescriptor get() = ends[0]
    private val writer get() = ends[1]

    /** Whether the recognizer has begun to read: more was put in than fits. */
    @Volatile
    var isRead = false
        private set

    /** Whether the recognizer took all of it, but for the little the pipe holds. */
    @Volatile
    var isReadToEnd = false
        private set

    init {
        // So small that even a recording of a second doesn't fit, and never waiting inside a write, which can't be cancelled.
        Os.fcntlInt(writer.fileDescriptor, SET_PIPE_SIZE, PIPE_BYTES)
        Os.fcntlInt(writer.fileDescriptor, OsConstants.F_SETFL, OsConstants.O_NONBLOCK)
    }

    /** Puts [recording] in, no faster than [allowedAfter] says, and closes the end: that is how a recording is over. */
    suspend fun feed(recording: File) {
        val bytes = recording.readBytes()
        val start = TimeSource.Monotonic.markNow()
        var done = 0
        writer.use {
            while (done < bytes.size) {
                val allowed = minOf(bytes.size, allowedAfter(start.elapsedNow()))
                val written = if (allowed > done) write(bytes, done, minOf(allowed - done, PIPE_BYTES)) else 0
                done += written
                if (done > PIPE_BYTES * MOST_PAGES) isRead = true
                if (done == bytes.size) isReadToEnd = true
                if (written == 0) delay(FULL_WAIT)
            }
        }
    }

    /** How many bytes went in; 0 when the pipe is full. */
    private fun write(bytes: ByteArray, from: Int, count: Int): Int = try {
        Os.write(writer.fileDescriptor, bytes, from, count)
    } catch (e: ErrnoException) {
        if (e.errno != OsConstants.EAGAIN) throw e
        0
    }

    override fun close() = ends.forEach { it.close() }

    internal companion object {
        /** Linux's F_SETPIPE_SZ, which OsConstants doesn't have. */
        private const val SET_PIPE_SIZE = 1031
        private const val PIPE_BYTES = 4096

        /** A phone with memory pages of 16 KB makes the pipe that large. */
        private const val MOST_PAGES = 4
        private val FULL_WAIT = 10.milliseconds
        private val HEAD_START = 15.seconds

        /** Times as fast as it was said. Google's recognizer still took eight times. */
        private const val PACE = 4

        /** The bytes of a recording that may be in after [elapsed]. */
        fun allowedAfter(elapsed: Duration): Int =
            ((HEAD_START + elapsed * PACE).inWholeMilliseconds * RECORDING_RATE / 1.seconds.inWholeMilliseconds * Short.SIZE_BYTES).toInt()
    }
}
