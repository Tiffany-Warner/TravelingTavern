package com.tiffles.travelingtavern.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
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
 * size is known before the first page has loaded.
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

    /** Reads the saved size, without holding up the app's start. */
    fun start() {
        scope.launch { mutex.withLock { _textSize.value = read() } }
    }

    override fun chooseTextSize(size: MessageTextSize) {
        scope.launch {
            mutex.withLock {
                if (size != _textSize.value && save(size)) _textSize.value = size
            }
        }
    }

    /** Nothing saved, a value this version doesn't know and a failed read are all [MessageTextSize.Standard]. */
    private suspend fun read(): MessageTextSize = try {
        val saved = dataStore.data.first()[SettingsKeys.MESSAGE_TEXT_SIZE]
        MessageTextSize.entries.firstOrNull { it.name == saved } ?: MessageTextSize.Standard
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't read the saved font size", e)
        MessageTextSize.Standard
    }

    private suspend fun save(size: MessageTextSize): Boolean = try {
        dataStore.edit { it[SettingsKeys.MESSAGE_TEXT_SIZE] = size.name }
        true
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't save the font size", e)
        false
    }

    private companion object {
        const val TAG = "ChatDisplay"
    }
}
