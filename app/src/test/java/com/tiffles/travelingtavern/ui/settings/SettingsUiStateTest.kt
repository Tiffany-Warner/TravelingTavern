package com.tiffles.travelingtavern.ui.settings

import com.tiffles.travelingtavern.domain.model.Protection
import com.tiffles.travelingtavern.domain.model.ExtensionState
import com.tiffles.travelingtavern.domain.model.LeaseStatus
import com.tiffles.travelingtavern.domain.model.ParkReason
import com.tiffles.travelingtavern.domain.model.ServerConfig
import com.tiffles.travelingtavern.ui.protection.ExtensionDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Settings tab's state: the saved server and its login (1.8), the app version, the Desktop
 * protection row (A8) and its install / update dialog, which hides while a scrim covers the app.
 */
class SettingsUiStateTest {

    private val row = Protection(ExtensionState.UpdateAvailable, extensionVersion = "0.2.0", untestedServer = false, stVersion = "1.19.1")
    private val dialog = ExtensionDialog.ConfirmUpdate
    private val holder = LeaseStatus.Holder(busy = false, connected = true)
    private val server = ServerConfig(baseUrl = "http://192.0.2.1:8000", username = null, hasPassword = false)

    private fun state(
        config: ServerConfig? = server,
        status: LeaseStatus = holder
    ) = settingsUiState(config, row, dialog, status, appVersion = "0.1.24")

    @Test
    fun `a holder page shows the row and the dialog`() {
        val state = state()

        assertEquals(row, state.protection)
        assertEquals(dialog, state.dialog)
    }

    @Test
    fun `the dialog hides under the scrim, the row stays`() {
        listOf(LeaseStatus.Parked(ParkReason.Lost), LeaseStatus.VersionMismatch(), LeaseStatus.NoDocumentStart).forEach {
            val state = state(status = it)

            assertEquals(row, state.protection)
            assertNull(it.toString(), state.dialog)
        }
    }

    @Test
    fun `shows the saved server address and the app version`() {
        val state = state()

        assertEquals("http://192.0.2.1:8000", state.serverUrl)
        assertEquals("0.1.24", state.appVersion)
    }

    @Test
    fun `a saved username means a login is saved`() {
        assertTrue(state(server.copy(username = "user", hasPassword = true)).hasLogin)
        assertTrue(state(server.copy(username = "user", hasPassword = false)).hasLogin)
        assertFalse(state(server).hasLogin)
    }

    @Test
    fun `no saved server shows no address and no login`() {
        val state = state(config = null)

        assertNull(state.serverUrl)
        assertFalse(state.hasLogin)
    }
}
