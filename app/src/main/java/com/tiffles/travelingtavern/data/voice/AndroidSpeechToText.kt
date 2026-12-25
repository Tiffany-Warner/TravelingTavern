package com.tiffles.travelingtavern.data.voice

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.system.ErrnoException
import android.util.Log
import androidx.annotation.RequiresApi
import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * [SpeechToText] with the speech recognition chosen in the phone's settings, in the phone's language. Android can hand
 * it a recording since version 13. One that doesn't know how listens through the microphone instead, so it is stopped
 * when it hasn't begun to read within [READ_LIMIT] of listening. Before that, Android may have to start it first, which
 * takes some seconds. What was heard is never logged.
 */
class AndroidSpeechToText @Inject constructor(@param:ApplicationContext private val context: Context) : SpeechToText {

    override suspend fun textOf(recording: File): HeardResult = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> HeardResult.Unavailable
        !SpeechRecognizer.isRecognitionAvailable(context) -> HeardResult.Unavailable
        else -> RecordingPipe().use { pipe ->
            coroutineScope {
                val feeding = launch(Dispatchers.IO) { pipe.feedOrLog(recording) }
                try {
                    recognize(pipe)
                } finally {
                    // Before the pipe is closed, so nothing is written to a closed one.
                    feeding.cancelAndJoin()
                }
            }
        }
    }

    /** A recognizer that stops reading early says itself what went wrong. */
    private suspend fun RecordingPipe.feedOrLog(recording: File) {
        try {
            feed(recording)
        } catch (e: ErrnoException) {
            Log.w(TAG, "The recognizer stopped reading", e)
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't read the recording", e)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun recognize(pipe: RecordingPipe): HeardResult = withContext(Dispatchers.Main) {
        val result = CompletableDeferred<HeardResult>()
        val started = CompletableDeferred<Unit>()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        try {
            recognizer.setRecognitionListener(Listener(started, result))
            recognizer.startListening(requestFor(pipe.reader))
            val heard = resultFrom(started, result, isRead = { pipe.isRead }, isReadToEnd = { pipe.isReadToEnd })
            if (heard == HeardResult.Failed || heard == HeardResult.Unavailable) Log.w(TAG, "No text: $heard, read: ${pipe.isRead}")
            heard
        } finally {
            recognizer.cancel()
            recognizer.destroy()
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun requestFor(audio: ParcelFileDescriptor) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, audio)
        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RECORDING_RATE)
        // To the end of the recording, not only to the first pause. One that stops there all the same: see [resultFrom].
        .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        .putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)

    /** Puts the parts together. One that doesn't work in parts gives one result. */
    private class Listener(
        private val started: CompletableDeferred<Unit>,
        private val result: CompletableDeferred<HeardResult>
    ) : RecognitionListener {
        private val parts = mutableListOf<String>()

        override fun onSegmentResults(segmentResults: Bundle) = add(segmentResults)

        override fun onEndOfSegmentedSession() = finish()

        override fun onResults(results: Bundle?) {
            add(results)
            finish()
        }

        override fun onError(error: Int) {
            Log.w(TAG, "Recognizer error $error")
            end(resultOf(error, parts))
        }

        private fun add(results: Bundle?) {
            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { parts += it }
        }

        private fun finish() = end(heard(parts))

        private fun end(heard: HeardResult) {
            result.complete(heard)
            listens()
        }

        private fun listens() {
            started.complete(Unit)
        }

        override fun onReadyForSpeech(params: Bundle?) = listens()
        override fun onBeginningOfSpeech() = listens()
        override fun onRmsChanged(rmsdB: Float) = listens()
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    internal companion object {
        val START_LIMIT = 15.seconds
        val READ_LIMIT = 3.seconds
        private const val TAG = "SpeechToText"

        /**
         * What the recognizer makes of the recording: it has begun once [started], and [result] is what it says itself.
         * One that listens without reading is given up, since it may be hearing the microphone. Words from one that
         * stopped before the end, for example at a pause, are only half a message, so they don't count.
         */
        suspend fun resultFrom(
            started: Deferred<Unit>,
            result: Deferred<HeardResult>,
            isRead: () -> Boolean,
            isReadToEnd: () -> Boolean
        ): HeardResult {
            if (withTimeoutOrNull(START_LIMIT) { started.await() } == null && !isRead()) return HeardResult.Failed
            val early = withTimeoutOrNull(READ_LIMIT) { result.await() }
            if (early == null && !isRead()) return HeardResult.Unavailable
            val heard = early ?: result.await()
            return if (heard is HeardResult.Words && !isReadToEnd()) HeardResult.Failed else heard
        }

        fun heard(parts: List<String>): HeardResult {
            val text = parts.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
            return if (text.any { it.isLetterOrDigit() }) HeardResult.Words(text) else HeardResult.NoWords
        }

        /** [parts]: what was heard before [error]. Silence after the last words is an error to some recognizers. */
        fun resultOf(error: Int, parts: List<String>): HeardResult = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> heard(parts)
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> HeardResult.Unavailable
            else -> HeardResult.Failed
        }
    }
}
