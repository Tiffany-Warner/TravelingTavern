package com.tiffles.travelingtavern.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import com.tiffles.travelingtavern.data.settings.SettingsKeys
import com.tiffles.travelingtavern.domain.model.appearance.MessageTextSize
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatDisplayRepositoryImplTest {

    private class FakeDataStore(saved: String? = null) : DataStore<Preferences> {
        val state = MutableStateFlow(if (saved == null) emptyPreferences() else preferencesOf(SettingsKeys.MESSAGE_TEXT_SIZE to saved))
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

    private fun TestScope.started(store: FakeDataStore) = ChatDisplayRepositoryImpl(store, this).also {
        assertNull(it.textSize.value)
        it.start()
        advanceUntilIdle()
    }

    @Test
    fun `a pick is saved and read again at the next start`() = runTest {
        val store = FakeDataStore()
        val repository = started(store)

        repository.chooseTextSize(MessageTextSize.ExtraLarge)
        advanceUntilIdle()

        assertEquals(MessageTextSize.ExtraLarge, repository.textSize.value)
        assertEquals(MessageTextSize.ExtraLarge, started(store).textSize.value)
    }

    @Test
    fun `nothing saved, an unknown value and a failed read are Standard`() = runTest {
        listOf(FakeDataStore(), FakeDataStore(saved = "Gigantic"), FakeDataStore(saved = "Large").apply { failReads = true })
            .forEach { assertEquals(MessageTextSize.Standard, started(it).textSize.value) }
    }

    @Test
    fun `a failed save keeps the old size`() = runTest {
        val repository = started(FakeDataStore(saved = "Small").apply { failWrites = true })

        repository.chooseTextSize(MessageTextSize.Large)
        advanceUntilIdle()

        assertEquals(MessageTextSize.Small, repository.textSize.value)
    }

    @Test
    fun `emotions show only once that was turned on, and stay as they are when it can't be saved`() = runTest {
        val store = FakeDataStore()
        val repository = started(store)
        assertEquals(false, repository.showsEmotions.value)

        repository.setShowsEmotions(true)
        advanceUntilIdle()
        assertEquals(true, repository.showsEmotions.value)
        assertEquals(true, started(store).showsEmotions.value)

        store.failWrites = true
        repository.setShowsEmotions(false)
        advanceUntilIdle()
        assertEquals(true, repository.showsEmotions.value)
        store.failReads = true
        assertEquals(false, started(store).showsEmotions.value)
    }

    @Test
    fun `of quick picks the last one wins`() = runTest {
        val store = FakeDataStore()
        val repository = started(store)

        listOf(MessageTextSize.Small, MessageTextSize.Large, MessageTextSize.Standard).forEach(repository::chooseTextSize)
        advanceUntilIdle()

        assertEquals(MessageTextSize.Standard, repository.textSize.value)
        assertEquals("Standard", store.state.value[SettingsKeys.MESSAGE_TEXT_SIZE])
    }

    @Test
    fun `the sizes are in order and Standard changes nothing`() {
        val scales = MessageTextSize.entries.map { it.scale }
        assertEquals(scales.sorted(), scales)
        assertEquals(1.0, MessageTextSize.Standard.scale, 0.0)
    }
}
