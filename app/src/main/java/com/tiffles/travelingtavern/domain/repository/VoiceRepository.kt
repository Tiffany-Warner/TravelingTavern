package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceConnectResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
import com.tiffles.travelingtavern.domain.model.voice.VoiceModel
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
import com.tiffles.travelingtavern.domain.model.voice.VoiceSettings
import com.tiffles.travelingtavern.domain.model.voice.Voices
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * The voices of the characters' voice notes. Who makes the audio is saved in SillyTavern, and so are the voices chosen
 * for a voice service. Which of this phone's voices a character has is saved on the phone, for the server in use, since
 * other phones have other voices.
 */
interface VoiceRepository {

    /** The voice settings, as SillyTavern has them. Null until it has said. */
    val settings: StateFlow<VoiceSettings?>

    /** Who makes the audio: [settings]' service. */
    val service: StateFlow<VoiceService?>

    /** The choices for the service in use. */
    val choices: Flow<VoiceChoices>

    /** The voices of the service in use, as last read by [loadVoices]; null before that. */
    val voices: StateFlow<Voices?>

    /**
     * Saves who turns the user's own voice notes into text. [key]: typed by the user for a service, for SillyTavern's own
     * store of keys; empty: the one saved there. Nothing is tried or sent to the service.
     */
    suspend fun setTextService(service: TextService, key: String = ""): VoiceServiceChange

    /** Saves [service], which needs nothing filled in: None or This phone. */
    suspend fun setService(service: VoiceService): VoiceServiceChange

    /**
     * Tries [service] with [form] and saves it as the one in use when it works. [key]: typed by the user, for
     * SillyTavern's own store of keys; empty: the one saved there. Cancel it to give up.
     */
    suspend fun connect(service: VoiceService, form: VoiceServiceForm, key: String): VoiceConnectResult

    /** Reads OpenRouter's speech models. */
    suspend fun loadModels(): Result<List<VoiceModel>>

    /**
     * Reads the voices of the service in use (again). A failure: the service or the phone's speech engine didn't answer; a
     * [com.tiffles.travelingtavern.domain.model.voice.VoiceFailureException] when it is known why.
     */
    suspend fun loadVoices(): Result<Voices>

    /** Reads this phone's voices, whatever is in use. */
    suspend fun loadPhoneVoices(): Result<Voices>

    /** Saves [voiceId] as the default voice. */
    suspend fun chooseForEveryone(voiceId: String): VoiceServiceChange

    /** Saves [voiceId] as [characterId]'s own voice; null: the default voice, saved as their choice. */
    suspend fun chooseForCharacter(characterId: String, voiceId: String?): VoiceServiceChange

    /** Saves whether [characterId] answers a voice note of the user's with one, whoever makes the audio. */
    suspend fun setAnswersInVoice(characterId: String, isOn: Boolean): VoiceServiceChange

    /**
     * Plays a short sample of [voice], one of [voices], and returns when it has ended; cancel it to stop. [onStarted]:
     * the sound starts now, unheard when the phone's media volume is 0 (`isVolumeOff`). Null once it was played, else why
     * it couldn't be.
     */
    suspend fun playSample(voice: Voice, onStarted: (isVolumeOff: Boolean) -> Unit): VoiceFailure?

    /** The user tapped the button under a character's voice note that couldn't be made: Character voices can help. */
    val setUpTaps: Flow<Unit>

    /** Stops the voice note that plays in the chat, for when Chat is left. */
    fun stopVoiceNote()
}
