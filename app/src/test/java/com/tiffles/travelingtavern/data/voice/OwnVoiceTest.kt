package com.tiffles.travelingtavern.data.voice

import android.speech.SpeechRecognizer
import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The parts of recording and speech recognition that need no phone. */
@OptIn(ExperimentalCoroutinesApi::class)
class OwnVoiceTest {

    private fun words(result: HeardResult) = (result as HeardResult.Words).text

    @Test
    fun `the recognized parts are joined into one text, and a text of only punctuation counts as no words`() {
        assertEquals("I made it home. The cat's fine.", words(AndroidSpeechToText.heard(listOf(" I made it home.", "", "The cat's fine. "))))
        assertEquals("早安", words(AndroidSpeechToText.heard(listOf("早安"))))
        listOf(emptyList(), listOf(" "), listOf("...", "?!")).forEach { assertEquals(HeardResult.NoWords, AndroidSpeechToText.heard(it)) }
        assertFalse("home" in AndroidSpeechToText.heard(listOf("home")).toString())
    }

    @Test
    fun `silence at the end keeps the words before it, and other errors drop them`() {
        assertEquals("Hey", words(AndroidSpeechToText.resultOf(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, listOf("Hey"))))
        assertEquals(HeardResult.NoWords, AndroidSpeechToText.resultOf(SpeechRecognizer.ERROR_NO_MATCH, emptyList()))
        assertEquals(HeardResult.Unavailable, AndroidSpeechToText.resultOf(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, emptyList()))
        listOf(SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, SpeechRecognizer.ERROR_SERVER).forEach {
            assertEquals(HeardResult.Failed, AndroidSpeechToText.resultOf(it, listOf("Hey")))
        }
    }

    /** What the recognizer does, each at its time in seconds; null: never. */
    private fun recognizer(starts: Int?, reads: Int?, ends: Int?, answers: Int?, result: HeardResult = HeardResult.Words("Hey")) = runTestFor { now ->
        val started = CompletableDeferred<Unit>()
        val heard = CompletableDeferred<HeardResult>()
        starts?.let { backgroundScope.launch { delay(it.seconds); started.complete(Unit) } }
        answers?.let { backgroundScope.launch { delay(it.seconds); heard.complete(result) } }
        AndroidSpeechToText.resultFrom(started, heard, { reads != null && now() >= reads }, { ends != null && now() >= ends })
    }

    /** What [test] gives, and after how many seconds. */
    private fun runTestFor(test: suspend TestScope.(now: () -> Long) -> HeardResult): Pair<HeardResult, Long> {
        lateinit var outcome: Pair<HeardResult, Long>
        runTest { outcome = test { currentTime / 1000 } to currentTime / 1000 }
        return outcome
    }

    @Test
    fun `a recognizer that doesn't read the recording is stopped, so it never hears the microphone`() {
        assertEquals(HeardResult.Unavailable to 3L, recognizer(starts = 0, reads = null, ends = null, answers = 40))
        assertEquals("counted from when it listens", HeardResult.Unavailable to 13L, recognizer(starts = 10, reads = null, ends = null, answers = 40))
        assertEquals("one that never starts", HeardResult.Failed to 15L, recognizer(starts = null, reads = null, ends = null, answers = null))
        assertEquals("Hey" to 40L, recognizer(starts = 1, reads = 2, ends = 30, answers = 40).let { words(it.first) to it.second })
        assertEquals("reads without saying that it listens", "Hey", words(recognizer(starts = null, reads = 1, ends = 5, answers = 20).first))
    }

    @Test
    fun `words are dropped when the recognizer stopped before the end of the recording`() {
        assertEquals(HeardResult.Failed to 2L, recognizer(starts = 0, reads = 0, ends = 9, answers = 2))
        assertEquals(HeardResult.Failed to 8L, recognizer(starts = 0, reads = 0, ends = 9, answers = 8))
        assertEquals("Hey", words(recognizer(starts = 0, reads = 0, ends = 1, answers = 2).first))
        assertEquals(HeardResult.NoWords, recognizer(starts = 0, reads = 0, ends = 9, answers = 5, result = HeardResult.NoWords).first)
    }

    @Test
    fun `a recording is fed in with a 15 second head start, then at four times its speed`() {
        val second = RECORDING_RATE * 2
        assertEquals(15 * second, RecordingPipe.allowedAfter(Duration.ZERO))
        assertEquals(55 * second, RecordingPipe.allowedAfter(10.seconds))
    }

    @Test
    fun `the loudness goes from 0 for near silence to 100 for the loudest`() {
        assertEquals(0, AndroidVoiceRecorder.levelOf(0.0))
        assertEquals(0, AndroidVoiceRecorder.levelOf(20.0))
        assertEquals(64, AndroidVoiceRecorder.levelOf(3276.8))
        assertEquals(100, AndroidVoiceRecorder.levelOf(32_768.0))
    }
}
