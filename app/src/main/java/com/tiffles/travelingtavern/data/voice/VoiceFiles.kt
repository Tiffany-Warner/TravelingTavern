package com.tiffles.travelingtavern.data.voice

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Where sound is in the app's cache: voice notes only while they are made or sent, the voices' samples until Android clears them. */
@Singleton
class VoiceFiles @Inject constructor(@ApplicationContext context: Context) {
    private val notes = File(context.cacheDir, "voice-notes")
    private val samples = File(context.cacheDir, "voice-samples")

    /** A new name for a voice note's sound; the caller deletes the file. */
    fun noteFile(extension: String): File {
        notes.mkdirs()
        return File(notes, UUID.randomUUID().toString() + extension)
    }

    /** What the user recorded as [id], in the shape [VoiceRecorder] makes it; whoever is done with it deletes it. */
    fun recordingFile(id: String): File {
        notes.mkdirs()
        return File(notes, "$id.pcm")
    }

    /** The sample known by [key]; it may not have been made yet. Its name doesn't say what kind of sound it is. */
    fun sampleFile(key: String): File {
        samples.mkdirs()
        val name = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(samples, "$name.sound")
    }

    /** Sound of voice notes that were being made or sent when the app was closed. */
    suspend fun deleteLeftovers() {
        withContext(Dispatchers.IO) { notes.listFiles()?.forEach { it.delete() } }
    }
}
