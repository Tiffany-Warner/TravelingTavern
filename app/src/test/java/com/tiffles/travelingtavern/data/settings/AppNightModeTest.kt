package com.tiffles.travelingtavern.data.settings

import android.app.UiModeManager
import com.tiffles.travelingtavern.domain.model.appearance.Appearance
import org.junit.Assert.assertEquals
import org.junit.Test

class AppNightModeTest {

    @Test
    fun `each choice has its night mode`() {
        assertEquals(UiModeManager.MODE_NIGHT_AUTO, nightModeOf(Appearance.SameAsPhone))
        assertEquals(UiModeManager.MODE_NIGHT_NO, nightModeOf(Appearance.Light))
        assertEquals(UiModeManager.MODE_NIGHT_YES, nightModeOf(Appearance.Dark))
    }
}
