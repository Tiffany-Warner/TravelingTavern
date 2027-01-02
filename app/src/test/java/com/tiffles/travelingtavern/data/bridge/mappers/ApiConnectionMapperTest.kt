package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.ApiChoiceDto
import com.tiffles.travelingtavern.data.bridge.ApiSetupDto
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.ConnectionProfileDto
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiChoice
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiForm
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiSetup
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiStatus
import com.tiffles.travelingtavern.domain.model.apiconnections.ConnectionProfile
import com.tiffles.travelingtavern.domain.model.apiconnections.KeyRule
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiConnectionMapperTest {

    private fun message(
        connected: Boolean = true,
        bypassed: Boolean = false,
        chatSources: List<ApiSetupDto> = emptyList(),
        profilesAvailable: Boolean = true,
        profiles: List<ConnectionProfileDto> = emptyList(),
        selectedProfile: String? = null
    ) = BridgeMessage.ApiConnection(
        api = "openai",
        chatSource = "custom",
        textType = "koboldcpp",
        connected = connected,
        bypassed = bypassed,
        model = "mock-model",
        autoConnect = true,
        apis = listOf(ApiChoiceDto("openai", "Chat Completion", setUp = true, form = "chat"), ApiChoiceDto("koboldhorde", "AI Horde")),
        chatSources = chatSources,
        profilesAvailable = profilesAvailable,
        profiles = profiles,
        selectedProfile = selectedProfile
    )

    @Test
    fun `a connection whose check was skipped shows as Not checked, never as Connected`() {
        assertEquals(ApiStatus.NotChecked, message(connected = true, bypassed = true).toDomain().status)
        assertEquals(ApiStatus.Connected, message(connected = true).toDomain().status)
        assertEquals(ApiStatus.NotConnected, message(connected = false, bypassed = true).toDomain().status)
    }

    @Test
    fun `the connection's fields and its list of APIs are read`() {
        val connection = message().toDomain()

        assertEquals("openai", connection.api)
        assertEquals("custom", connection.chatSource)
        assertEquals("koboldcpp", connection.textType)
        assertEquals("mock-model", connection.model)
        assertTrue(connection.autoConnect)
        assertEquals(
            listOf(ApiChoice("openai", "Chat Completion", ApiForm.Chat), ApiChoice("koboldhorde", "AI Horde", null)),
            connection.apis
        )
    }

    @Test
    fun `a set-up source maps its key rule, saved key, address and model kind`() {
        val dto = ApiSetupDto(
            id = "custom", name = "Custom (OpenAI-compatible)", setUp = true, key = "optional", keyLabel = "",
            hasAddress = true, address = "http://192.0.2.1:5001/v1", modelKind = "text", model = "mock-model"
        )

        val setup = message(chatSources = listOf(dto)).toDomain().chatSources.single()

        assertEquals(
            ApiSetup(
                id = "custom", name = "Custom (OpenAI-compatible)", setUp = true, key = KeyRule.Optional, keyLabel = "",
                hasAddress = true, address = "http://192.0.2.1:5001/v1", modelKind = ModelKind.Text, model = "mock-model"
            ),
            setup
        )
        assertTrue(setup.keySaved)
    }

    @Test
    fun `each key rule and each kind of model list is read`() {
        val sources = listOf(
            ApiSetupDto("a", setUp = true, key = "required", modelKind = "list"),
            ApiSetupDto("b", setUp = true, key = "none", modelKind = "server")
        )

        val mapped = message(chatSources = sources).toDomain().chatSources

        assertEquals(KeyRule.Required, mapped[0].key)
        assertEquals(ModelKind.List, mapped[0].modelKind)
        assertFalse(mapped[0].keySaved)
        assertEquals(KeyRule.None, mapped[1].key)
        assertEquals(ModelKind.Server, mapped[1].modelKind)
    }

    @Test
    fun `an unknown key rule or model kind makes the option Set up in full SillyTavern`() {
        val sources = listOf(
            ApiSetupDto("a", "A", setUp = true, key = "sometimes", modelKind = "list"),
            ApiSetupDto("b", "B", setUp = true, key = "required", modelKind = "voice")
        )

        val mapped = message(chatSources = sources).toDomain().chatSources

        assertEquals(listOf(false, false), mapped.map { it.setUp })
        assertEquals(listOf("A", "B"), mapped.map { it.name })
    }

    @Test
    fun `an API with an unknown form, or not set up, gets no form`() {
        val apis = listOf(ApiChoiceDto("x", "X", setUp = true, form = "voice"), ApiChoiceDto("y", "Y", setUp = false, form = "chat"))

        val mapped = message().copy(apis = apis).toDomain().apis

        assertEquals(listOf(null, null), mapped.map { it.form })
    }

    @Test
    fun `profiles and the selected one`() {
        val connection = message(
            profiles = listOf(ConnectionProfileDto("p1", "Mock")),
            selectedProfile = "p1"
        ).toDomain()

        assertTrue(connection.profilesAvailable)
        assertEquals(listOf(ConnectionProfile("p1", "Mock")), connection.profiles)
        assertEquals("p1", connection.selectedProfileId)
    }

    @Test
    fun `a selected profile that isn't in the list counts as none`() {
        assertNull(message(profiles = emptyList(), selectedProfile = "gone").toDomain().selectedProfileId)
    }

    @Test
    fun `profiles unavailable means no profiles and none selected`() {
        val connection = message(
            profilesAvailable = false,
            profiles = listOf(ConnectionProfileDto("p1", "Mock")),
            selectedProfile = "p1"
        ).toDomain()

        assertFalse(connection.profilesAvailable)
        assertTrue(connection.profiles.isEmpty())
        assertNull(connection.selectedProfileId)
    }

    @Test
    fun `the none profile name carries over and selectedProfile resolves`() {
        val connection = message(profiles = listOf(ConnectionProfileDto("p1", "Mock")), selectedProfile = "p1")
            .copy(noneProfileName = "<None>").toDomain()

        assertEquals("<None>", connection.noneProfileName)
        assertEquals(ConnectionProfile("p1", "Mock"), connection.selectedProfile)
    }
}
