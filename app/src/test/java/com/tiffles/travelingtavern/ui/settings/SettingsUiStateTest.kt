package com.tiffles.travelingtavern.ui.settings

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.model.presets.Presets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Settings list's state: the default persona, the saved server (host and port) and
 * its login, the Overwrite protection status and the app version.
 */
class SettingsUiStateTest {

    private val server = ServerConfig(baseUrl = "http://192.0.2.1:8000", username = null, hasPassword = false)
    private val protection = ProtectionStatus.Known(
        Protection(ExtensionState.Installed, extensionVersion = "0.2.0", untestedServer = false, stVersion = "1.19.1")
    )

    private fun persona(name: String, isDefault: Boolean) = Persona(
        avatarId = "$name.png",
        name = name,
        title = "",
        description = "",
        pictureUrl = null,
        isActive = false,
        isDefault = isDefault
    )

    private fun state(
        config: ServerConfig? = server,
        personas: List<Persona>? = emptyList(),
        status: ProtectionStatus = protection,
        page: PageState = PageState.Ready
    ) = settingsUiState(config, personas, status, appVersion = "0.1.26", page = page)

    @Test
    fun `a page that failed to load makes SillyTavern's rows unavailable`() {
        val failed = state(personas = null, status = ProtectionStatus.Checking, page = PageState.Error(PageError.AuthFailed))

        assertTrue(failed.sillyTavernUnavailable)
    }

    @Test
    fun `a loading or loaded page leaves the rows as they are`() {
        assertFalse(state(page = PageState.Loading).sillyTavernUnavailable)
        assertFalse(state(page = PageState.Ready).sillyTavernUnavailable)
    }

    @Test
    fun `the Presets row names the preset in use, or says checking, another API, or none`() {
        assertEquals(PresetsRow.Checking, presetsRowOf(null))
        assertEquals(PresetsRow.OtherApi, presetsRowOf(Presets(emptyList(), "A", isChatCompletion = false)))
        assertEquals(PresetsRow.Using("A"), presetsRowOf(Presets(listOf("A"), "A")))
        assertEquals(PresetsRow.NoneInUse, presetsRowOf(Presets(listOf("A"), null)))
    }

    @Test
    fun `personas not reported yet are still being checked`() {
        assertEquals(DefaultPersona.Checking, state(personas = null).defaultPersona)
    }

    @Test
    fun `the default persona is named`() {
        val personas = listOf(persona("Ann", isDefault = false), persona("Bea", isDefault = true))

        assertEquals(DefaultPersona.Named("Bea"), state(personas = personas).defaultPersona)
    }

    @Test
    fun `the Personas row says when there is no default persona or no persona at all`() {
        assertEquals(DefaultPersona.None, state(personas = listOf(persona("Ann", isDefault = false))).defaultPersona)
        assertEquals(DefaultPersona.None, state(personas = emptyList()).defaultPersona)
    }

    @Test
    fun `the server shows host and port, without the scheme`() {
        assertEquals("192.0.2.1:8000", state().serverAddress)
        assertEquals("desktop.tail1234.ts.net", state(server.copy(baseUrl = "https://desktop.tail1234.ts.net")).serverAddress)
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

        assertNull(state.serverAddress)
        assertFalse(state.hasLogin)
    }

    @Test
    fun `carries the protection status and the app version`() {
        val state = state(status = ProtectionStatus.Off(untilRestart = true))

        assertEquals(ProtectionStatus.Off(untilRestart = true), state.protection)
        assertEquals("0.1.26", state.appVersion)
    }
}
