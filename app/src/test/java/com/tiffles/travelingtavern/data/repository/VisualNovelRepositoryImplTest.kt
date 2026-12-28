package com.tiffles.travelingtavern.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.tiffles.travelingtavern.data.settings.SettingsKeys
import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.IOException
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VisualNovelRepositoryImplTest {

    private class FakeDataStore(saved: Preferences = emptyPreferences()) : DataStore<Preferences> {
        val state = MutableStateFlow(saved)
        var failReads = false
        var failWrites = false

        override val data: Flow<Preferences> = flow {
            if (failReads) throw IOException("no read")
            emitAll(state)
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (failWrites) throw IOException("no write")
            return transform(state.value).also { state.value = it }
        }
    }

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.w(any<String>(), any<String>(), any()) } returns 0
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun TestScope.started(store: FakeDataStore) = VisualNovelRepositoryImpl(store, this).also {
        assertNull(it.settings.value)
        it.start()
        advanceUntilIdle()
    }

    @Test
    fun `quick changes all count, and are read again at the next start`() = runTest {
        val store = FakeDataStore()
        val repository = started(store)
        repository.turn(true)
        repository.chooseMessages(MessageLook.Immersion)
        repository.chooseRoom(TextRoom.FullScreen)
        advanceUntilIdle()

        val expected = VisualNovelSettings(isOn = true, messages = MessageLook.Immersion, room = TextRoom.FullScreen)
        assertEquals(expected, repository.settings.value)
        assertEquals(expected, started(store).settings.value)
    }

    @Test
    fun `at first it is off, with Boxes in Half screen, also after a failed read and with unknown values`() = runTest {
        val unknown = FakeDataStore()
        unknown.updateData {
            it.toMutablePreferences().apply {
                this[SettingsKeys.VISUAL_NOVEL_MESSAGES] = "Clouds"
                this[SettingsKeys.VISUAL_NOVEL_ROOM] = "Attic"
            }
        }
        listOf(FakeDataStore(), unknown, FakeDataStore().apply { failReads = true })
            .forEach { assertEquals(VisualNovelSettings(false, MessageLook.Boxes, TextRoom.HalfScreen), started(it).settings.value) }
    }

    @Test
    fun `two quick taps turn it on and off again`() = runTest {
        val repository = started(FakeDataStore())
        repository.toggle()
        repository.toggle()
        advanceUntilIdle()
        assertEquals(false, repository.settings.value?.isOn)
    }

    @Test
    fun `after a failed read a change leaves the other saved choices alone`() = runTest {
        val store = FakeDataStore()
        started(store).chooseMessages(MessageLook.Immersion)
        advanceUntilIdle()
        store.failReads = true
        val repository = started(store)
        store.failReads = false
        repository.turn(true)
        advanceUntilIdle()
        assertEquals(VisualNovelSettings(isOn = true, messages = MessageLook.Immersion), started(store).settings.value)
    }

    @Test
    fun `a failed save changes nothing`() = runTest {
        val repository = started(FakeDataStore().apply { failWrites = true })
        repository.turn(true)
        advanceUntilIdle()
        assertEquals(false, repository.settings.value?.isOn)
        assertFalse(repository.saveIntroSeen())
    }

    @Test
    fun `whether the sheet was shown is kept, and a failed read says so`() = runTest {
        val store = FakeDataStore()
        val repository = started(store)
        assertEquals(false, repository.isIntroSeen())
        assertTrue(repository.saveIntroSeen())
        assertEquals(true, started(store).isIntroSeen())
        store.failReads = true
        assertNull(repository.isIntroSeen())
    }
}
