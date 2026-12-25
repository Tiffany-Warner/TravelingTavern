package com.tiffles.travelingtavern.data.voice

import android.speech.SpeechRecognizer
import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The parts of recording and speech recognition that need no phone. */
class OwnVoiceTest {

    private fun words(result: HeardResult) = (result as HeardResult.Words).text

    @Test
    fun `the recognizer's parts make one text, and nothing but signs is no text`() {
        assertEquals("I made it home. The cat's fine.", words(AndroidSpeechToText.heard(listOf(" I made it home.", "", "The cat's fine. "))))
        assertEquals("早安", words(AndroidSpeechToText.heard(listOf("早安"))))
        listOf(emptyList(), listOf(" "), listOf("...", "?!")).forEach { assertEquals(HeardResult.NoWords, AndroidSpeechToText.heard(it)) }
        assertFalse("home" in AndroidSpeechToText.heard(listOf("home")).toString())
    }

    @Test
    fun `silence at the end keeps the words before it, any other error doesn't send half a message`() {
        assertEquals("Hey", words(AndroidSpeechToText.resultOf(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, listOf("Hey"))))
        assertEquals(HeardResult.NoWords, AndroidSpeechToText.resultOf(SpeechRecognizer.ERROR_NO_MATCH, emptyList()))
        assertEquals(HeardResult.Unavailable, AndroidSpeechToText.resultOf(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, emptyList()))
        listOf(SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, SpeechRecognizer.ERROR_SERVER).forEach {
            assertEquals(HeardResult.Failed, AndroidSpeechToText.resultOf(it, listOf("Hey")))
        }
    }

    @Test
    fun `a recording goes in with a head start, then four times as fast as it was said`() {
        val second = RECORDING_RATE * 2
        assertEquals(15 * second, RecordingPipe.allowedAfter(Duration.ZERO))
        assertEquals(55 * second, RecordingPipe.allowedAfter(10.seconds))
    }

    @Test
    fun `loudness counts from hardly heard to the loudest`() {
        assertEquals(0, AndroidVoiceRecorder.levelOf(0.0))
        assertEquals(0, AndroidVoiceRecorder.levelOf(20.0))
        assertEquals(64, AndroidVoiceRecorder.levelOf(3276.8))
        assertEquals(100, AndroidVoiceRecorder.levelOf(32_768.0))
    }
}
