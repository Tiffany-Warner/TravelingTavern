package com.tiffles.travelingtavern.ui.chat.visualnovel

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.core.view.WindowCompat

/**
 * Light status and navigation bar icons while a picture is behind the chat, also in the light theme. With a banner behind the status bar
 * ([isBehindStatusBar] false) its icons stay as they are.
 */
@Composable
internal fun LightBarIcons(isBehindStatusBar: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val isDark = isSystemInDarkTheme()
    DisposableEffect(window, isDark, isBehindStatusBar) {
        val icons = WindowCompat.getInsetsController(window, window.decorView)
        if (isBehindStatusBar) icons.isAppearanceLightStatusBars = false
        icons.isAppearanceLightNavigationBars = false
        onDispose {
            icons.isAppearanceLightStatusBars = !isDark
            icons.isAppearanceLightNavigationBars = !isDark
        }
    }
}
