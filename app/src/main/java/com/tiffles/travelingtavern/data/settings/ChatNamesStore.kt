package com.tiffles.travelingtavern.data.settings

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.tiffles.travelingtavern.domain.model.chats.RecentChat
import com.tiffles.travelingtavern.domain.repository.ChatNamesRepository
import com.tiffles.travelingtavern.domain.repository.chatNameKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** [ChatNamesRepository] in the settings DataStore: one JSON object of key to name. Names are never logged. */
@Singleton
class ChatNamesStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : ChatNamesRepository {

    override val names: Flow<Map<String, String>> = dataStore.data
        .map { prefs -> prefs[SettingsKeys.CHAT_NAMES] }
        .distinctUntilChanged()
        .map(::decode)

    /** Writes under the best key only, so a name from before the chat had an id moves to the id. */
    override suspend fun rename(chat: RecentChat, name: String) {
        val keys = chatNameKeys(chat)
        val best = keys.firstOrNull() ?: return
        dataStore.edit { prefs ->
            val others = decode(prefs[SettingsKeys.CHAT_NAMES]) - keys.toSet()
            val all = if (name.isBlank()) others else others + (best to name)
            prefs[SettingsKeys.CHAT_NAMES] = Json.encodeToString(all)
        }
    }

    private fun decode(stored: String?): Map<String, String> {
        if (stored == null) return emptyMap()
        return runCatching { Json.decodeFromString<Map<String, String>>(stored) }
            .onFailure { Log.w(TAG, "Chat names unreadable: ${it.javaClass.simpleName}") }
            .getOrDefault(emptyMap())
    }

    private companion object {
        const val TAG = "ChatNamesStore"
    }
}
