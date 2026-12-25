package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.voice.PhoneVoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * The voices of the characters' voice notes. Who makes the audio is saved in SillyTavern; which of this phone's
 * voices a character has is saved on the phone, for the server in use, since other phones have other voices.
 */
interface VoiceRepository {

    /** Who makes the audio, as SillyTavern has it saved. Null until it has said. */
    val service: StateFlow<VoiceService?>

    /** The choices for the server in use. */
    val choices: Flow<PhoneVoiceChoices>

    /** This phone's voices, as last read by [loadPhoneVoices]; null before that. */
    val phoneVoices: StateFlow<PhoneVoices?>

    suspend fun setService(service: VoiceService): VoiceServiceChange

    /** Reads this phone's voices (again). A failure: the phone's speech engine didn't answer. */
    suspend fun loadPhoneVoices(): Result<PhoneVoices>

    /** Saves [voiceId] as the voice for everyone. */
    suspend fun chooseForEveryone(voiceId: String): Result<Unit>

    /** Saves [voiceId] as [characterId]'s own voice; null: the same as everyone. */
    suspend fun chooseForCharacter(characterId: String, voiceId: String?): Result<Unit>

    /**
     * Plays a short sample of [voiceId] and returns when it has ended; cancel it to stop. [onStarted]: the sound
     * starts now. False when it couldn't be made or played.
     */
    suspend fun playSample(voiceId: String, onStarted: () -> Unit): Boolean

    /** Stops the voice note that plays or is being made in the chat, for when Chat is left. */
    fun stopVoiceNote()
}
