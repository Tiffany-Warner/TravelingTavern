package com.tiffles.travelingtavern.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Whether Advanced's first-visit banner ("Changes here save to your SillyTavern…", 1.8) was shown. */
interface AdvancedBannerFlag {
    val seen: Flow<Boolean>

    suspend fun markSeen()
}

@Singleton
class AdvancedBannerStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : AdvancedBannerFlag {

    override val seen: Flow<Boolean> = dataStore.data
        .map { it[SettingsKeys.ADVANCED_BANNER_SEEN] == true }
        .distinctUntilChanged()

    override suspend fun markSeen() {
        dataStore.edit { it[SettingsKeys.ADVANCED_BANNER_SEEN] = true }
    }
}
