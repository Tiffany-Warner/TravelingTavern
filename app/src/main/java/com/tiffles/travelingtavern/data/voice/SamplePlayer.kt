package com.tiffles.travelingtavern.data.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Plays a voice's sample. */
interface SamplePlayer {
    /**
     * Plays [file] and returns when it ended or another app took the sound; cancel it to stop. False: the file can't be
     * played. Throws [IllegalStateException] when Android doesn't give the app the sound, during a call for example.
     */
    suspend fun play(file: File, onStarted: () -> Unit): Boolean
}

/** [SamplePlayer] with MediaPlayer. Asks for the sound first, so another app's music stops meanwhile. */
class AndroidSamplePlayer @Inject constructor(@param:ApplicationContext private val context: Context) : SamplePlayer {

    override suspend fun play(file: File, onStarted: () -> Unit): Boolean = withContext(Dispatchers.Main) {
        val ended = CompletableDeferred<Boolean>()
        val sound = context.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(SPEECH)
            .setOnAudioFocusChangeListener { change -> if (change < 0) ended.complete(true) }
            .build()
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(SPEECH)
            player.setOnCompletionListener { ended.complete(true) }
            player.setOnErrorListener { _, _, _ -> ended.complete(false) }
            player.setDataSource(file.path)
            withContext(Dispatchers.IO) { player.prepare() }
            check(sound.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { "No sound" }
            player.start()
            onStarted()
            ended.await()
        } catch (_: IOException) {
            false
        } finally {
            player.release()
            sound.abandonAudioFocusRequest(focus)
        }
    }

    private companion object {
        val SPEECH: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
}
