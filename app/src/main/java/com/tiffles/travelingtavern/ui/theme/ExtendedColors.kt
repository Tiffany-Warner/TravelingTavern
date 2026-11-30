package com.tiffles.travelingtavern.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Colors Material 3's color scheme has no role for. [statusOk]: a status that is fine (a Settings
 * row's green check); only for status, never decoration (ui-guidelines.md → Color).
 */
@Immutable
data class ExtendedColors(val statusOk: Color)

internal val LightExtendedColors = ExtendedColors(statusOk = StatusOkLight)
internal val DarkExtendedColors = ExtendedColors(statusOk = StatusOkDark)

internal val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }

/** The app's extended colors, set by [TravelingTavernTheme]: `MaterialTheme.extendedColors.statusOk`. */
val MaterialTheme.extendedColors: ExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendedColors.current
