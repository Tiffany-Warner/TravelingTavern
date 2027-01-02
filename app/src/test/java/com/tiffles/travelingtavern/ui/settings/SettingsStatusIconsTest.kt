package com.tiffles.travelingtavern.ui.settings

import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.ui.apiconnections.previewConnection
import com.tiffles.travelingtavern.ui.settings.components.RowStatusIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Settings rows' status icons: grey for off on purpose, red only for problems. */
class SettingsStatusIconsTest {

    private fun known(extension: ExtensionState) = ProtectionStatus.Known(
        Protection(extension, extensionVersion = "0.2.0", untestedServer = false, stVersion = "1.19.1")
    )

    @Test
    fun `protection still being checked has no icon`() {
        assertNull(protectionIcon(ProtectionStatus.Checking))
    }

    @Test
    fun `protection installed, or with an update available, is ok`() {
        assertEquals(RowStatusIcon.Ok, protectionIcon(known(ExtensionState.Installed)))
        assertEquals(RowStatusIcon.Ok, protectionIcon(known(ExtensionState.UpdateAvailable)))
    }

    @Test
    fun `protection turned off on this phone is off, for either cause`() {
        assertEquals(RowStatusIcon.Off, protectionIcon(ProtectionStatus.Off(untilRestart = false)))
        assertEquals(RowStatusIcon.Off, protectionIcon(ProtectionStatus.Off(untilRestart = true)))
    }

    @Test
    fun `extension not installed, or the app too old, is a problem`() {
        assertEquals(RowStatusIcon.Problem, protectionIcon(known(ExtensionState.NotInstalled)))
        assertEquals(RowStatusIcon.Problem, protectionIcon(known(ExtensionState.AppUpdateNeeded)))
    }

    @Test
    fun `connection not reported yet has no icon`() {
        assertNull(apiIcon(ApiRowStatus()))
    }

    @Test
    fun `a working connection shows the check mark`() {
        assertEquals(RowStatusIcon.Ok, apiIcon(ApiRowStatus(previewConnection())))
    }

    @Test
    fun `not checked and not connected are off, never a problem`() {
        assertEquals(RowStatusIcon.Off, apiIcon(ApiRowStatus(previewConnection(bypassed = true))))
        assertEquals(RowStatusIcon.Off, apiIcon(ApiRowStatus(previewConnection(connected = false))))
    }
}
