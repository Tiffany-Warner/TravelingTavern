package com.tiffles.travelingtavern.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.tiffles.travelingtavern.data.settings.SettingsKeys
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.appearance.MessageTextSize
import com.tiffles.travelingtavern.domain.repository.ChatDisplayRepository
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

/**
 * [ChatDisplayRepository] in the settings DataStore. Call [start] once, from `Application.onCreate`, so the
 * choices are known before the first page has loaded.
 */
@Singleton
class ChatDisplayRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @param:ApplicationScope private val scope: CoroutineScope
) : ChatDisplayRepository {

    /** One read or change at a time, in the order they were asked for. */
    private val mutex = Mutex()

    private val _textSize = MutableStateFlow<MessageTextSize?>(null)
    override val textSize: StateFlow<MessageTextSize?> = _textSize.asStateFlow()

    private val _showsEmotions = MutableStateFlow<Boolean?>(null)
    override val showsEmotions: StateFlow<Boolean?> = _showsEmotions.asStateFlow()

    /** Reads the saved choices, without holding up the app's start. */
    fun start() {
        scope.launch {
            mutex.withLock {
                val saved = read()
                _textSize.value = saved.textSize()
                _showsEmotions.value = saved?.get(SettingsKeys.SHOW_VOICE_EMOTIONS) ?: false
            }
        }
    }

    override fun chooseTextSize(size: MessageTextSize) {
        scope.launch {
            mutex.withLock {
                if (size != _textSize.value && save { it[SettingsKeys.MESSAGE_TEXT_SIZE] = size.name }) _textSize.value = size
            }
        }
    }

    override fun setShowsEmotions(isOn: Boolean) {
        scope.launch {
            mutex.withLock {
                if (isOn != _showsEmotions.value && save { it[SettingsKeys.SHOW_VOICE_EMOTIONS] = isOn }) _showsEmotions.value = isOn
            }
        }
    }

    /** Null after a failed read, which counts as nothing saved. */
    private suspend fun read(): Preferences? = try {
        dataStore.data.first()
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't read how chats look", e)
        null
    }

    /** Nothing saved and a value this version doesn't know are both [MessageTextSize.Standard]. */
    private fun Preferences?.textSize(): MessageTextSize {
        val saved = this?.get(SettingsKeys.MESSAGE_TEXT_SIZE)
        return MessageTextSize.entries.firstOrNull { it.name == saved } ?: MessageTextSize.Standard
    }

    private suspend fun save(change: (MutablePreferences) -> Unit): Boolean = try {
        dataStore.edit { change(it) }
        true
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't save how chats look", e)
        false
    }

    private companion object {
        const val TAG = "ChatDisplay"
    }
}
