package com.tiffles.travelingtavern.ui.theme

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class LightContrastTest {

    @Test
    fun `secondary text is readable on every light surface`() {
        val scheme = LightColorScheme
        val surfaces = mapOf(
            "background" to scheme.background,
            "surface" to scheme.surface,
            "surfaceVariant" to scheme.surfaceVariant,
            "surfaceContainerLowest" to scheme.surfaceContainerLowest,
            "surfaceContainerLow" to scheme.surfaceContainerLow,
            "surfaceContainer" to scheme.surfaceContainer,
            "surfaceContainerHigh" to scheme.surfaceContainerHigh,
            "surfaceContainerHighest" to scheme.surfaceContainerHighest
        )
        surfaces.forEach { (name, surface) ->
            val ratio = (surface.luminance() + 0.05f) / (scheme.onSurfaceVariant.luminance() + 0.05f)
            assertTrue("$name: $ratio", ratio >= 4.5f)
        }
    }
}
