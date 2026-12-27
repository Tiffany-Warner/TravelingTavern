package com.tiffles.travelingtavern.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.tiffles.travelingtavern.data.settings.AppNightMode
import com.tiffles.travelingtavern.data.settings.SettingsKeys
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.appearance.Appearance
import com.tiffles.travelingtavern.domain.repository.AppearanceRepository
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
 * [AppearanceRepository] in the settings DataStore, applied through [AppNightMode]. The app keeps its
 * own copy because Android's can't be read back, and applies it at every start, so the two can't drift
 * apart. Call [start] once, from `Application.onCreate`.
 */
@Singleton
class AppearanceRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val nightMode: AppNightMode,
    @ApplicationScope private val scope: CoroutineScope
) : AppearanceRepository {

    /** One read or change at a time, in the order they were asked for. */
    private val mutex = Mutex()

    private val _appearance = MutableStateFlow<Appearance?>(null)
    override val appearance: StateFlow<Appearance?> = _appearance.asStateFlow()

    /** Reads the saved choice and applies it, without holding up the app's start. */
    fun start() {
        scope.launch { mutex.withLock { apply(read()) } }
    }

    override fun choose(appearance: Appearance) {
        scope.launch {
            mutex.withLock {
                if (appearance != _appearance.value && save(appearance)) apply(appearance)
            }
        }
    }

    private fun apply(appearance: Appearance) {
        _appearance.value = appearance
        nightMode.set(appearance)
    }

    /** Nothing saved, a value this version doesn't know and a failed read are all [Appearance.SameAsPhone]. */
    private suspend fun read(): Appearance = try {
        val saved = dataStore.data.first()[SettingsKeys.APPEARANCE]
        Appearance.entries.firstOrNull { it.name == saved } ?: Appearance.SameAsPhone
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't read the saved appearance", e)
        Appearance.SameAsPhone
    }

    private suspend fun save(appearance: Appearance): Boolean = try {
        dataStore.edit { it[SettingsKeys.APPEARANCE] = appearance.name }
        true
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't save the appearance", e)
        false
    }

    private companion object {
        const val TAG = "Appearance"
    }
}
