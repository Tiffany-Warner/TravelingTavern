package com.tiffles.travelingtavern.data.settings

import android.app.UiModeManager
import android.content.Context
import com.tiffles.travelingtavern.domain.model.appearance.Appearance
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Android's own per-app dark mode setting, which `isSystemInDarkTheme()` and the `-night` resources follow. */
interface AppNightMode {
    fun set(appearance: Appearance)
}

/**
 * Android keeps the value itself and shows the opening screen in it, but has no way to read it back.
 * A change recreates the activity; setting the same value again does nothing.
 */
class AndroidAppNightMode @Inject constructor(@ApplicationContext private val context: Context) : AppNightMode {
    override fun set(appearance: Appearance) =
        context.getSystemService(UiModeManager::class.java).setApplicationNightMode(nightModeOf(appearance))
}

/** For one app, `MODE_NIGHT_AUTO` clears its own setting, so it follows the phone (checked on Android 15). */
internal fun nightModeOf(appearance: Appearance): Int = when (appearance) {
    Appearance.SameAsPhone -> UiModeManager.MODE_NIGHT_AUTO
    Appearance.Light -> UiModeManager.MODE_NIGHT_NO
    Appearance.Dark -> UiModeManager.MODE_NIGHT_YES
}
