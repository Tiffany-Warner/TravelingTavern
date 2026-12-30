package com.tiffles.travelingtavern.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.tiffles.travelingtavern.data.settings.SettingsKeys
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.domain.repository.VisualNovelRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** [VisualNovelRepository] in the settings DataStore. Call [start] once, from `Application.onCreate`. */
@Singleton
class VisualNovelRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @param:ApplicationScope private val scope: CoroutineScope
) : VisualNovelRepository {

    /** One read or change at a time, in the order they were asked for. */
    private val mutex = Mutex()

    private val _settings = MutableStateFlow<VisualNovelSettings?>(null)
    override val settings: StateFlow<VisualNovelSettings?> = _settings.asStateFlow()

    /** Reads the saved settings, without holding up the app's start. */
    fun start() {
        scope.launch { mutex.withLock { _settings.value = read() } }
    }

    override fun turn(on: Boolean) = change { it.copy(isOn = on) }

    override fun toggle() = change { it.copy(isOn = !it.isOn) }

    override fun chooseMessages(look: MessageLook) = change { it.copy(messages = look) }

    override fun chooseRoom(room: TextRoom) = change { it.copy(room = room) }

    private fun change(to: (VisualNovelSettings) -> VisualNovelSettings) {
        scope.launch {
            mutex.withLock {
                val now = _settings.value ?: return@withLock
                val next = to(now)
                if (next != now && save { it.put(next, before = now) }) _settings.value = next
            }
        }
    }

    override suspend fun isIntroSeen(): Boolean? = try {
        dataStore.data.first()[SettingsKeys.VISUAL_NOVEL_INTRO_SEEN] ?: false
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't read whether the mode was explained", e)
        null
    }

    override suspend fun saveIntroSeen(): Boolean = save { it[SettingsKeys.VISUAL_NOVEL_INTRO_SEEN] = true }

    /** Nothing saved, a value this version doesn't know and a failed read are all the usual look, with the mode off. */
    private suspend fun read(): VisualNovelSettings = try {
        val saved = dataStore.data.first()
        val usual = VisualNovelSettings()
        VisualNovelSettings(
            isOn = saved[SettingsKeys.VISUAL_NOVEL_ON] ?: usual.isOn,
            messages = MessageLook.entries.firstOrNull { it.name == saved[SettingsKeys.VISUAL_NOVEL_MESSAGES] } ?: usual.messages,
            room = TextRoom.entries.firstOrNull { it.name == saved[SettingsKeys.VISUAL_NOVEL_ROOM] } ?: usual.room
        )
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't read the saved settings", e)
        VisualNovelSettings()
    }

    /** Writes only what changed: after a failed read the rest isn't what is saved. */
    private fun MutablePreferences.put(next: VisualNovelSettings, before: VisualNovelSettings) {
        if (next.isOn != before.isOn) this[SettingsKeys.VISUAL_NOVEL_ON] = next.isOn
        if (next.messages != before.messages) this[SettingsKeys.VISUAL_NOVEL_MESSAGES] = next.messages.name
        if (next.room != before.room) this[SettingsKeys.VISUAL_NOVEL_ROOM] = next.room.name
    }

    private suspend fun save(write: (MutablePreferences) -> Unit): Boolean = try {
        dataStore.edit { write(it) }
        true
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't save", e)
        false
    }

    private companion object {
        const val TAG = "VisualNovel"
    }
}
