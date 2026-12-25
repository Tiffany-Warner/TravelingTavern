package com.tiffles.travelingtavern.data.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/**
 * [PhoneSpeech] with Android's TextToSpeech and the engine chosen in the phone's settings. Each call connects to the
 * engine and lets go of it afterwards, so a changed engine or a newly installed voice counts at once.
 */
@Singleton
class AndroidPhoneSpeech @Inject constructor(@param:ApplicationContext private val context: Context) : PhoneSpeech {

    override suspend fun voices(): List<EngineVoice> = withEngine { engine ->
        engine.usableVoices().map { EngineVoice(it.name, it.locale) }
    }

    override suspend fun speak(text: String, voiceId: String, wav: File) = withEngine { engine ->
        val voice = engine.usableVoices().firstOrNull { it.name == voiceId } ?: throw PhoneSpeechException("The voice is gone")
        if (engine.setVoice(voice) != TextToSpeech.SUCCESS) throw PhoneSpeechException("The voice was refused")
        val ended = CompletableDeferred<Boolean>()
        engine.setOnUtteranceProgressListener(EndListener(ended))
        if (engine.synthesizeToFile(text, Bundle(), wav, UUID.randomUUID().toString()) != TextToSpeech.SUCCESS) {
            throw PhoneSpeechException("The text was refused")
        }
        if (!ended.await()) throw PhoneSpeechException("The engine failed")
    }

    private suspend fun <T> withEngine(block: suspend (TextToSpeech) -> T): T = withContext(Dispatchers.IO) {
        val status = CompletableDeferred<Int>()
        val engine = TextToSpeech(context) { status.complete(it) }
        try {
            val answer = withTimeoutOrNull(CONNECT_LIMIT) { status.await() }
            if (answer != TextToSpeech.SUCCESS) throw PhoneSpeechException("No speech engine")
            block(engine)
        } finally {
            // Also ends what it is still reading, after a cancel.
            engine.stop()
            engine.shutdown()
        }
    }

    /** Installed voices that work offline: what a character says never leaves the phone for its audio. */
    private fun TextToSpeech.usableVoices(): List<Voice> = voices.orEmpty().filterNotNull().filter {
        !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
    }

    private class EndListener(private val ended: CompletableDeferred<Boolean>) : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            ended.complete(true)
        }

        @Deprecated("Android still asks for this one", ReplaceWith("onError(utteranceId, errorCode)"))
        override fun onError(utteranceId: String?) {
            ended.complete(false)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            ended.complete(false)
        }

        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            ended.complete(false)
        }
    }

    private companion object {
        val CONNECT_LIMIT = 10.seconds
    }
}
