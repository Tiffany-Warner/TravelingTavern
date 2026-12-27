package com.tiffles.travelingtavern.data.voice

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Sound as 16-bit samples, [channels] of them for each moment, [sampleRate] moments a second. */
class WavAudio(val samples: ShortArray, val sampleRate: Int, val channels: Int) {

    val length: Duration get() = (samples.size.toDouble() / channels / sampleRate).seconds

    /** How loud each of [bars] equal parts is, from 0 to 100, where 100 is the loudest part. Silence stays flat. */
    fun wave(bars: Int): List<Int> {
        val loudness = List(bars) { bar ->
            val from = (samples.size.toLong() * bar / bars).toInt()
            val to = (samples.size.toLong() * (bar + 1) / bars).toInt()
            loudness(from, to)
        }
        val loudest = maxOf(loudness.max(), HARDLY_HEARD)
        return loudness.map { (it / loudest * FULL).roundToInt() }
    }

    /** Writes it as a WAV file. */
    fun writeTo(file: File) {
        val bytes = samples.size * Short.SIZE_BYTES
        val frame = channels * Short.SIZE_BYTES
        val out = ByteBuffer.allocate(HEADER_BYTES + bytes).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(HEADER_BYTES - CHUNK_HEADER + bytes).put("WAVEfmt ".toByteArray()).putInt(FORMAT_LENGTH)
            .putShort(1).putShort(channels.toShort()).putInt(sampleRate).putInt(sampleRate * frame)
            .putShort(frame.toShort()).putShort(SAMPLE_BITS.toShort()).put("data".toByteArray()).putInt(bytes)
        out.asShortBuffer().put(samples)
        file.writeBytes(out.array())
    }

    private fun loudness(from: Int, to: Int): Double = samples.loudness(from, to)

    companion object {
        private const val FULL = 100

        /** The hum of a microphone nobody speaks into is no louder than this. */
        private const val HARDLY_HEARD = 100.0
        private const val RIFF_HEADER = 12
        private const val CHUNK_HEADER = 8
        private const val FORMAT_LENGTH = 16
        private const val SAMPLE_BITS = 16
        private const val HEADER_BYTES = RIFF_HEADER + CHUNK_HEADER + FORMAT_LENGTH + CHUNK_HEADER

        /** Reads a [file] of nothing but 16-bit samples of one channel, as the microphone gives them. */
        fun readSamples(file: File, sampleRate: Int): WavAudio {
            val bytes = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            return WavAudio(ShortArray(bytes.remaining()).also { bytes.get(it) }, sampleRate, channels = 1)
        }

        /** Reads a WAV [file]; null when it isn't one, holds no sound, or its samples aren't 16-bit. */
        fun read(file: File): WavAudio? {
            val bytes = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            if (bytes.limit() < RIFF_HEADER || bytes.name(0) != "RIFF" || bytes.name(8) != "WAVE") return null
            var channels = 0
            var sampleRate = 0
            var at = RIFF_HEADER
            while (at + CHUNK_HEADER <= bytes.limit()) {
                val start = at + CHUNK_HEADER
                val rest = bytes.limit() - start
                // An engine that was still writing its header leaves a wrong length: then the rest of the file counts.
                val length = bytes.getInt(at + 4).let { if (it < 0 || it > rest) rest else it }
                when (bytes.name(at)) {
                    "fmt " -> {
                        if (length < FORMAT_LENGTH || bytes.getShort(start + 14).toInt() != SAMPLE_BITS) return null
                        channels = bytes.getShort(start + 2).toInt()
                        sampleRate = bytes.getInt(start + 4)
                    }
                    "data" -> return samplesOf(bytes, start, length, sampleRate, channels)
                }
                // Chunks start at even places.
                at = start + length + length % 2
            }
            return null
        }

        private fun samplesOf(bytes: ByteBuffer, start: Int, length: Int, sampleRate: Int, channels: Int): WavAudio? {
            if (sampleRate <= 0 || channels <= 0) return null
            val samples = ShortArray(length / Short.SIZE_BYTES)
            if (samples.isEmpty()) return null
            bytes.position(start)
            bytes.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
            return WavAudio(samples, sampleRate, channels)
        }

        private fun ByteBuffer.name(at: Int): String = String(CharArray(4) { Char(get(at + it).toInt() and 0xFF) })
    }
}

/** The average strength of the samples in [from] until [to], from 0 to 32,768. */
internal fun ShortArray.loudness(from: Int, to: Int): Double {
    if (to <= from) return 0.0
    var sum = 0.0
    for (i in from until to) sum += this[i].toDouble() * this[i]
    return sqrt(sum / (to - from))
}
