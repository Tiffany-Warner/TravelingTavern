package com.tiffles.travelingtavern.data.voice

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.tiffles.travelingtavern.data.settings.SettingsKeys
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoiceChoices
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** The voices chosen on this phone, for the saved server, in the settings DataStore. Unreadable ones count as none. */
@Singleton
class PhoneVoiceStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    serverConfig: ServerConfigRepository
) {
    private val server: Flow<String> = serverConfig.observe().map { serverKey(it?.baseUrl.orEmpty()) }.distinctUntilChanged()

    val choices: Flow<PhoneVoiceChoices> =
        combine(dataStore.data, server) { prefs, key -> read(prefs)[key].toDomain() }.distinctUntilChanged()

    suspend fun setEveryone(voiceId: String) = update { it.copy(everyone = voiceId) }

    /** Null [voiceId]: [characterId] has no voice of their own any more. */
    suspend fun setCharacter(characterId: String, voiceId: String?) = update {
        it.copy(characters = if (voiceId == null) it.characters - characterId else it.characters + (characterId to voiceId))
    }

    private suspend fun update(change: (StoredVoices) -> StoredVoices) {
        val key = server.first()
        dataStore.edit { prefs ->
            val all = read(prefs)
            prefs[SettingsKeys.PHONE_VOICES] = Json.encodeToString(all + (key to change(all[key] ?: StoredVoices())))
        }
    }

    private fun read(prefs: Preferences): Map<String, StoredVoices> = try {
        prefs[SettingsKeys.PHONE_VOICES]?.let { STORED.decodeFromString<Map<String, StoredVoices>>(it) }.orEmpty()
    } catch (_: SerializationException) {
        emptyMap()
    }

    private fun StoredVoices?.toDomain() = PhoneVoiceChoices(this?.everyone, this?.characters.orEmpty())

    /** Enough of a fingerprint to tell servers apart, so the address isn't kept a second time. */
    private fun serverKey(address: String): String =
        MessageDigest.getInstance("SHA-256").digest(address.toByteArray()).take(KEY_BYTES).joinToString("") { "%02x".format(it) }

    @Serializable
    private data class StoredVoices(val everyone: String? = null, val characters: Map<String, String> = emptyMap())

    private companion object {
        const val KEY_BYTES = 8
        val STORED = Json { ignoreUnknownKeys = true }
    }
}
