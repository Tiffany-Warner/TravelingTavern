package com.tiffles.travelingtavern.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import com.tiffles.travelingtavern.data.settings.AppNightMode
import com.tiffles.travelingtavern.data.settings.SettingsKeys
import com.tiffles.travelingtavern.domain.model.appearance.Appearance
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppearanceRepositoryImplTest {

    /** What happened, in order: "saved …" and "applied …". */
    private val events = mutableListOf<String>()

    private inner class FakeDataStore(saved: String? = null) : DataStore<Preferences> {
        val state = MutableStateFlow(if (saved == null) emptyPreferences() else preferencesOf(SettingsKeys.APPEARANCE to saved))
        var failReads = false
        var failWrites = false

        /** Holds the first read back, as a slow disk would. */
        var readGate: CompletableDeferred<Unit>? = null

        override val data: Flow<Preferences> = flow {
            readGate?.await()
            if (failReads) throw IOException("no read")
            emitAll(state)
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (failWrites) throw IOException("no write")
            return transform(state.value).also {
                state.value = it
                events += "saved ${it[SettingsKeys.APPEARANCE]}"
            }
        }
    }

    private val nightMode = object : AppNightMode {
        override fun set(appearance: Appearance) {
            events += "applied $appearance"
        }
    }

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.w(any<String>(), any<String>(), any()) } returns 0
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun TestScope.started(store: FakeDataStore) = AppearanceRepositoryImpl(store, nightMode, this).also {
        it.start()
        advanceUntilIdle()
    }

    @Test
    fun `the saved choice is applied at start`() = runTest {
        val repository = started(FakeDataStore(saved = "Dark"))

        assertEquals(Appearance.Dark, repository.appearance.value)
        assertEquals(listOf("applied Dark"), events)
    }

    @Test
    fun `without a saved or readable choice the app looks the same as the phone`() = runTest {
        listOf(FakeDataStore(), FakeDataStore(saved = "Sepia"), FakeDataStore(saved = "Dark").apply { failReads = true })
            .forEach { store ->
                events.clear()
                assertEquals(Appearance.SameAsPhone, started(store).appearance.value)
                assertEquals(listOf("applied SameAsPhone"), events)
            }
    }

    @Test
    fun `picking saves first, then applies`() = runTest {
        val repository = started(FakeDataStore())
        events.clear()

        repository.choose(Appearance.Light)
        advanceUntilIdle()

        assertEquals(listOf("saved Light", "applied Light"), events)
        assertEquals(Appearance.Light, repository.appearance.value)
    }

    @Test
    fun `a failed save applies nothing and keeps the old choice`() = runTest {
        val store = FakeDataStore(saved = "Light")
        val repository = started(store)
        events.clear()
        store.failWrites = true

        repository.choose(Appearance.Dark)
        advanceUntilIdle()

        assertEquals(emptyList<String>(), events)
        assertEquals(Appearance.Light, repository.appearance.value)

        store.failWrites = false
        repository.choose(Appearance.Dark)
        advanceUntilIdle()
        assertEquals(listOf("saved Dark", "applied Dark"), events)
    }

    @Test
    fun `picking the current choice does nothing`() = runTest {
        val repository = started(FakeDataStore(saved = "Light"))
        events.clear()

        repository.choose(Appearance.Light)
        advanceUntilIdle()

        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun `of quick picks the last one wins`() = runTest {
        val store = FakeDataStore()
        val repository = started(store)

        listOf(Appearance.Light, Appearance.Dark, Appearance.SameAsPhone).forEach(repository::choose)
        advanceUntilIdle()

        assertEquals("applied SameAsPhone", events.last())
        assertEquals("SameAsPhone", store.state.value[SettingsKeys.APPEARANCE])
        assertEquals(Appearance.SameAsPhone, repository.appearance.value)
    }

    @Test
    fun `a pick made while the saved choice is still read isn't undone by it`() = runTest {
        val store = FakeDataStore(saved = "Light").apply { readGate = CompletableDeferred() }
        val repository = started(store)
        assertNull(repository.appearance.value)

        repository.choose(Appearance.Dark)
        advanceUntilIdle()
        store.readGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals("applied Dark", events.last())
        assertEquals(Appearance.Dark, repository.appearance.value)
    }
}
