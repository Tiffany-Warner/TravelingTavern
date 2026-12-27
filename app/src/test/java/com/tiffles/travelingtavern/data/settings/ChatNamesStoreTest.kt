package com.tiffles.travelingtavern.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.model.chats.RecentChat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatNamesStoreTest {

    /** File-backed DataStore can't overwrite its file on a Windows JVM, so the tests keep it in memory. */
    private class InMemoryDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }

    private val store = ChatNamesStore(InMemoryDataStore())
    private val withId = RecentChat(character("Mara"), "Hi", null, chatFile = "Mara - 1", chatId = "id-1")
    private val withoutId = withId.copy(chatId = null)

    @Test
    fun `names are kept by chat and a blank one removes`() = runTest {
        store.rename(withId, "Beach \"trip\"")
        store.rename(withoutId.copy(chatFile = "Mara - 2"), "Bakery")
        assertEquals(mapOf("id-1" to "Beach \"trip\"", "Mara.png/Mara - 2" to "Bakery"), store.names.first())

        store.rename(withId, "  ")
        assertEquals(mapOf("Mara.png/Mara - 2" to "Bakery"), store.names.first())
    }

    @Test
    fun `a name from before the chat had an id moves to the id`() = runTest {
        store.rename(withoutId, "Old")
        store.rename(withId, "New")
        assertEquals(mapOf("id-1" to "New"), store.names.first())
    }
}
