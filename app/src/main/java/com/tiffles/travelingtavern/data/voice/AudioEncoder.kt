package com.tiffles.travelingtavern.data.voice

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Turns sound into a small file every browser plays. */
interface AudioEncoder {
    /** Writes [audio] as M4A to [target]; throws when the phone can't. */
    suspend fun encode(audio: WavAudio, target: File)
}

/** [AudioEncoder] with the phone's own AAC encoder, at a bit rate made for speech. */
class AacEncoder @Inject constructor() : AudioEncoder {

    override suspend fun encode(audio: WavAudio, target: File) = withContext(Dispatchers.IO) {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(formatOf(audio), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val muxer = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                Encoding(codec, muxer, audio).run { coroutineContext.ensureActive() }
            } finally {
                muxer.release()
            }
        } finally {
            codec.release()
        }
    }

    private fun formatOf(audio: WavAudio) =
        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, audio.sampleRate, audio.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
        }

    /** One file: the samples go into the codec piece by piece, and what comes out goes into the muxer. */
    private class Encoding(private val codec: MediaCodec, private val muxer: MediaMuxer, private val audio: WavAudio) {
        private var given = 0
        private var allGiven = false
        private var track = -1

        suspend fun run(checkActive: suspend () -> Unit) {
            val info = MediaCodec.BufferInfo()
            var ended = false
            while (!ended) {
                checkActive()
                if (!allGiven) giveSamples()
                ended = takeOutput(info)
            }
            muxer.stop()
        }

        private fun giveSamples() {
            val index = codec.dequeueInputBuffer(WAIT.inWholeMicroseconds)
            if (index < 0) return
            val buffer = checkNotNull(codec.getInputBuffer(index))
            val count = minOf(buffer.remaining() / Short.SIZE_BYTES / audio.channels * audio.channels, audio.samples.size - given)
            buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(audio.samples, given, count)
            val time = (given.toDouble() / audio.channels / audio.sampleRate).seconds
            given += count
            allGiven = given >= audio.samples.size
            val flags = if (allGiven) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
            codec.queueInputBuffer(index, 0, count * Short.SIZE_BYTES, time.inWholeMicroseconds, flags)
        }

        /** True once the last of it came out. */
        private fun takeOutput(info: MediaCodec.BufferInfo): Boolean {
            val index = codec.dequeueOutputBuffer(info, WAIT.inWholeMicroseconds)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.outputFormat)
                muxer.start()
            }
            if (index < 0) return false
            writeSample(checkNotNull(codec.getOutputBuffer(index)), info)
            codec.releaseOutputBuffer(index, false)
            return info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
        }

        /** The codec's own settings also come out as a buffer; the muxer already has them from the format. */
        private fun writeSample(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) muxer.writeSampleData(track, buffer, info)
        }
    }

    private companion object {
        const val BIT_RATE = 32_000
        val WAIT = 10.milliseconds
    }
}
