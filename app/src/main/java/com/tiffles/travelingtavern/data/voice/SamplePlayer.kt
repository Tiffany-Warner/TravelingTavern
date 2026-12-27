package com.tiffles.travelingtavern.data.voice

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import com.tiffles.travelingtavern.domain.model.voice.PlayingEnd
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Plays a voice's sample, or what the user recorded. */
interface SamplePlayer {
    /**
     * Plays [file] and returns when it ended or another app took the sound; cancel it to stop. [onStarted]: it starts now,
     * unheard when the phone's media volume is 0 (`isVolumeOff`). False: the file can't be played. Throws
     * [SoundTakenException] when Android doesn't give the app the sound, or another app takes it before anything was heard.
     */
    suspend fun play(file: File, onStarted: (isVolumeOff: Boolean) -> Unit): Boolean

    /** The same from the place [from] on. [onPlayed]: how far it is, some times a second. */
    suspend fun playFrom(file: File, from: Duration, onPlayed: (Duration) -> Unit): PlayingEnd
}

/** Another app took the sound as it started, after [played]: too short to be heard. */
internal fun wasUnheard(end: PlayingEnd, played: Duration): Boolean = end == PlayingEnd.Interrupted && played < HEARD_AFTER

private val HEARD_AFTER = 200.milliseconds

/** [SamplePlayer] with MediaPlayer. Asks for the sound first, so another app's music stops meanwhile. */
class AndroidSamplePlayer @Inject constructor(@param:ApplicationContext private val context: Context) : SamplePlayer {

    override suspend fun play(file: File, onStarted: (isVolumeOff: Boolean) -> Unit): Boolean =
        playSound(file, prepare = {}) { player, ended ->
            onStarted(context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
            ended.await().also { if (wasUnheard(it, player.currentPosition.milliseconds)) throw SoundTakenException() }
        } != PlayingEnd.Failed

    override suspend fun playFrom(file: File, from: Duration, onPlayed: (Duration) -> Unit): PlayingEnd =
        playSound(file, prepare = { it.seekTo(from.inWholeMilliseconds, MediaPlayer.SEEK_CLOSEST) }) { player, ended ->
            coroutineScope {
                val watching = launch {
                    while (true) {
                        delay(PLAYED_EVERY)
                        onPlayed(player.currentPosition.milliseconds)
                    }
                }
                ended.await().also { watching.cancel() }
            }
        }

    /** Starts [file] once [prepare] had the player, and has [untilEnd] wait for its end. */
    private suspend fun playSound(
        file: File,
        prepare: (MediaPlayer) -> Unit,
        untilEnd: suspend (MediaPlayer, ended: CompletableDeferred<PlayingEnd>) -> PlayingEnd
    ): PlayingEnd = withContext(Dispatchers.Main) {
        val ended = CompletableDeferred<PlayingEnd>()
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(SPEECH_SOUND)
            player.setOnCompletionListener { ended.complete(PlayingEnd.Finished) }
            player.setOnErrorListener { _, _, _ -> ended.complete(PlayingEnd.Failed) }
            player.setDataSource(file.path)
            withContext(Dispatchers.IO) { player.prepare() }
            prepare(player)
            context.withSoundFocus(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, onTaken = { ended.complete(PlayingEnd.Interrupted) }) {
                player.start()
                untilEnd(player, ended)
            }
        } catch (_: IOException) {
            PlayingEnd.Failed
        } finally {
            player.release()
        }
    }

    private companion object {
        val PLAYED_EVERY = 50.milliseconds
    }
}
