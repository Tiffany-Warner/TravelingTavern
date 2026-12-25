package com.tiffles.travelingtavern.data.voice

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.tiffles.travelingtavern.data.settings.SettingsKeys
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoiceChoices
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** File-backed DataStore can't overwrite its file on a Windows JVM, so the tests keep it in memory. */
internal class InMemoryPreferences : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        transform(state.value).also { state.value = it }
}

class PhoneVoiceStoreTest {

    private val server = MutableStateFlow<ServerConfig?>(ServerConfig("http://192.0.2.1:8000", username = null, hasPassword = false))
    private val config: ServerConfigRepository = mockk { every { observe() } returns server }
    private val dataStore = InMemoryPreferences()
    private val store = PhoneVoiceStore(dataStore, config)

    @Test
    fun `choices are kept, changed and taken away`() = runTest {
        assertEquals(PhoneVoiceChoices(), store.choices.first())
        store.setEveryone("a")
        store.setCharacter("Theo.png", "b")
        store.setCharacter("Mira.png", "c")
        assertEquals(PhoneVoiceChoices("a", mapOf("Theo.png" to "b", "Mira.png" to "c")), store.choices.first())
        store.setCharacter("Theo.png", null)
        assertEquals(PhoneVoiceChoices("a", mapOf("Mira.png" to "c")), store.choices.first())
    }

    @Test
    fun `each server has its own, and its address isn't stored`() = runTest {
        store.setEveryone("a")
        server.value = ServerConfig("http://192.0.2.2:8000", username = null, hasPassword = false)
        assertEquals(PhoneVoiceChoices(), store.choices.first())
        store.setEveryone("b")
        server.value = ServerConfig("http://192.0.2.1:8000", username = null, hasPassword = false)
        assertEquals("a", store.choices.first().everyone)
        assertFalse("192.0.2" in dataStore.data.first()[SettingsKeys.PHONE_VOICES].orEmpty())
    }

    @Test
    fun `damaged choices count as none and can be made again`() = runTest {
        listOf("{", "[]", """{"x":3}""").forEach { damaged ->
            dataStore.edit { it[SettingsKeys.PHONE_VOICES] = damaged }
            assertEquals(PhoneVoiceChoices(), store.choices.first())
            store.setEveryone("a")
            assertEquals("a", store.choices.first().everyone)
        }
    }
}
