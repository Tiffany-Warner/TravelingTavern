package com.tiffles.travelingtavern.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Whether full SillyTavern's first-visit banner ("Changes here save to your SillyTavern…", 1.8) was shown. */
interface FullSillyTavernBannerFlag {
    val seen: Flow<Boolean>

    suspend fun markSeen()
}

@Singleton
class FullSillyTavernBannerStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : FullSillyTavernBannerFlag {

    override val seen: Flow<Boolean> = dataStore.data
        .map { it[SettingsKeys.FULL_SILLYTAVERN_BANNER_SEEN] == true }
        .distinctUntilChanged()

    override suspend fun markSeen() {
        dataStore.edit { it[SettingsKeys.FULL_SILLYTAVERN_BANNER_SEEN] = true }
    }
}
