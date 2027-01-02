package com.tiffles.travelingtavern.data.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.time.Duration.Companion.milliseconds

/** A WAV file with [samples]; [extra] bytes in a chunk before the sound, [dataLength] as its header claims. */
internal fun wavOf(samples: ShortArray, rate: Int = 1000, bits: Int = 16, extra: Int = 0, dataLength: Int = samples.size * 2): ByteArray {
    val extraSize = if (extra > 0) 8 + extra + extra % 2 else 0
    val out = ByteBuffer.allocate(44 + extraSize + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    out.put("RIFF".toByteArray()).putInt(out.capacity() - 8).put("WAVE".toByteArray())
    out.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(bits.toShort())
    if (extra > 0) out.put("LIST".toByteArray()).putInt(extra).put(ByteArray(extra + extra % 2))
    out.put("data".toByteArray()).putInt(dataLength)
    samples.forEach { out.putShort(it) }
    return out.array()
}

class WavAudioTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun read(bytes: ByteArray): WavAudio? = WavAudio.read(File(folder.root, "a.wav").apply { writeBytes(bytes) })

    @Test
    fun `the samples, rate and length are read, even with other data in front of them`() {
        val samples = shortArrayOf(1, -2, 300, -400)
        listOf(0, 3, 4).forEach { extra ->
            val audio = checkNotNull(read(wavOf(samples, extra = extra)))
            assertEquals(samples.toList(), audio.samples.toList())
            assertEquals(1000, audio.sampleRate)
            assertEquals(4.milliseconds, audio.length)
        }
    }

    @Test
    fun `an unfinished header counts the rest of the file`() {
        listOf(-1, 9999).forEach { assertEquals(3, read(wavOf(shortArrayOf(1, 2, 3), dataLength = it))?.samples?.size) }
    }

    @Test
    fun `files that aren't a usable WAV recording are refused`() {
        assertNull(read(ByteArray(0)))
        assertNull(read("RIFF but not really a wave".toByteArray()))
        assertNull(read(wavOf(shortArrayOf(1), bits = 8)))
        assertNull(read(wavOf(shortArrayOf())))
        assertNull(read(wavOf(shortArrayOf(1, 2)).copyOf(30)))
    }

    @Test
    fun `samples from the microphone become a file that reads back the same`() {
        val samples = shortArrayOf(1, -2, 300, -400)
        val raw = File(folder.root, "a.pcm").apply { writeBytes(wavOf(samples).drop(44).toByteArray()) }
        val audio = WavAudio.readSamples(raw, 16_000)
        val wav = File(folder.root, "b.wav").also { audio.writeTo(it) }
        assertEquals(wavOf(samples, rate = 16_000).toList(), wav.readBytes().toList())
    }

    @Test
    fun `the wave of a silent recording is flat`() = assertEquals(listOf(3, 3), WavAudio(ShortArray(10) { 3 }, 1000, 1).wave(2))

    @Test
    fun `the wave's bars are measured against the loudest part`() {
        val audio = WavAudio(ShortArray(100) { if (it < 50) 1000 else if (it < 75) 500 else 0 }, 1000, 1)
        assertEquals(listOf(100, 100, 50, 0), audio.wave(4))
        assertEquals(List(25) { 0 }, WavAudio(ShortArray(10), 1000, 1).wave(25))
        assertEquals(25, WavAudio(ShortArray(3) { 9 }, 1000, 1).wave(25).size)
    }
}
