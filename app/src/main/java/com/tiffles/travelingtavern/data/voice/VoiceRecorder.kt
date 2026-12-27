package com.tiffles.travelingtavern.data.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Records the user's voice. */
interface VoiceRecorder {
    /**
     * Records into [target] (nothing but samples, [RECORDING_RATE] a second, 16 bit, one channel) until [stop] is
     * complete, [limit] is reached or another app takes the sound, a call for example; cancel it to give up. The
     * microphone is let go of on every way out. [onHeard]: the length so far and how loud it is now, from 0 to 100, some
     * times a second and on another thread. Throws when the microphone can't be used.
     */
    suspend fun record(target: File, limit: Duration, stop: Deferred<Unit>, onHeard: (length: Duration, level: Int) -> Unit)
}

/** What speech recognizers ask for. */
internal const val RECORDING_RATE = 16_000

/** [VoiceRecorder] with Android's AudioRecord. The caller has made sure of the permission. */
class AndroidVoiceRecorder @Inject constructor(@param:ApplicationContext private val context: Context) : VoiceRecorder {

    override suspend fun record(target: File, limit: Duration, stop: Deferred<Unit>, onHeard: (Duration, Int) -> Unit) {
        val taken = CompletableDeferred<Unit>()
        context.withSoundFocus(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE, onTaken = { taken.complete(Unit) }) {
            withContext(Dispatchers.IO) {
                val microphone = openMicrophone()
                try {
                    microphone.startRecording()
                    if (microphone.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IOException("The microphone is in use")
                    target.outputStream().use { file ->
                        microphone.readInto(file, limit, isOver = { stop.isCompleted || taken.isCompleted }, onHeard)
                    }
                } finally {
                    microphone.release()
                }
            }
        }
    }

    // The permission is asked for before a recording starts; without it Android refuses, which counts as a failure.
    @SuppressLint("MissingPermission")
    private fun openMicrophone(): AudioRecord {
        val smallest = AudioRecord.getMinBufferSize(RECORDING_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val microphone = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            RECORDING_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(smallest, RECORDING_RATE * Short.SIZE_BYTES)
        )
        if (microphone.state != AudioRecord.STATE_INITIALIZED) {
            microphone.release()
            throw IOException("No microphone")
        }
        return microphone
    }

    private suspend fun AudioRecord.readInto(file: OutputStream, limit: Duration, isOver: () -> Boolean, onHeard: (Duration, Int) -> Unit) {
        val samples = ShortArray(RECORDING_RATE / HEARD_PER_SECOND)
        val bytes = ByteBuffer.allocate(samples.size * Short.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        val most = (limit.inWholeMilliseconds * RECORDING_RATE / 1.seconds.inWholeMilliseconds).toInt()
        var count = 0
        while (!isOver() && count < most) {
            coroutineContext.ensureActive()
            val read = read(samples, 0, minOf(samples.size, most - count), AudioRecord.READ_BLOCKING)
            if (read < 0) throw IOException("The microphone stopped: $read")
            bytes.clear()
            bytes.asShortBuffer().put(samples, 0, read)
            file.write(bytes.array(), 0, read * Short.SIZE_BYTES)
            count += read
            onHeard((count.toDouble() / RECORDING_RATE).seconds, levelOf(samples.loudness(0, read)))
        }
    }

    internal companion object {
        private const val HEARD_PER_SECOND = 12
        private const val LOUDEST = 32_768.0
        private const val DECIBELS_PER_TENFOLD = 20

        /** Quieter than this many decibels below the loudest possible counts as silence. */
        private const val SILENCE = 55

        /** Speech is much quieter than the loudest a microphone takes, and is heard in steps like these. */
        fun levelOf(loudness: Double): Int {
            if (loudness < 1) return 0
            val belowLoudest = DECIBELS_PER_TENFOLD * log10(loudness / LOUDEST)
            return ((belowLoudest + SILENCE) / SILENCE * 100).roundToInt().coerceIn(0, 100)
        }
    }
}
