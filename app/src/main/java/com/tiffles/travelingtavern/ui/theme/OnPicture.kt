package com.tiffles.travelingtavern.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** The app's own colors while [OnPictureTheme] has others. */
private val LocalAppColorScheme = staticCompositionLocalOf<ColorScheme?> { null }

/**
 * Colors for what stands see-through on a dark picture, in both app themes: light text and icons, and quiet light containers.
 * [base]: the dark color the picture fades into; null for the app's own colors, so that a screen keeps its state when that changes.
 */
@Composable
fun OnPictureTheme(base: Color?, content: @Composable () -> Unit) {
    val app = MaterialTheme.colorScheme
    val colors = remember(app, base) {
        if (base == null) app else DarkColorScheme.copy(
            background = base,
            onSurfaceVariant = OnPictureVariant,
            surfaceContainerHighest = OnPictureContainer
        )
    }
    val contentColor = if (base == null) LocalContentColor.current else colors.onSurface
    CompositionLocalProvider(LocalAppColorScheme provides app, LocalContentColor provides contentColor) {
        MaterialTheme(colorScheme = colors, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content)
    }
}

/** The app's own colors again, for a menu or a sheet opened from inside [OnPictureTheme]. */
@Composable
fun AppColors(content: @Composable () -> Unit) {
    val colors = LocalAppColorScheme.current ?: MaterialTheme.colorScheme
    MaterialTheme(colorScheme = colors, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content)
}
