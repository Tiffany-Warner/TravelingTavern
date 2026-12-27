package com.tiffles.travelingtavern.data.voice

import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import java.io.File

/** Turns what the user recorded into text. */
interface SpeechToText {
    /** The words in [recording], a file as [VoiceRecorder] makes it. Cancelling stops the work. */
    suspend fun textOf(recording: File): HeardResult
}
