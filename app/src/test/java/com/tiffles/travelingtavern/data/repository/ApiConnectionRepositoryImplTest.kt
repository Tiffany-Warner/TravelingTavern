package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.LeaseStateStore
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.ApiStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApiConnectionRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val repository = ApiConnectionRepositoryImpl(bridge, client, mockk<WebViewHolder>(relaxed = true))

    private val state = """{"v":1,"type":"apiConnection","api":"openai","chatSource":"custom","connected":true,"bypassed":true,"model":"mock-model"}"""

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `connection is null until the page reports it, then typed`() = runTest {
        assertNull(repository.connection.first())

        bridge.onRawMessage(state)

        val connection = repository.connection.first()!!
        assertEquals("custom", connection.chatSource)
        assertEquals(ApiStatus.NotChecked, connection.status)
    }

    @Test
    fun `refresh asks the page once it is ready and returns on its answer`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        coEvery { client.requestApiConnection() } answers {
            bridge.onRawMessage(state)
            true
        }

        repository.refresh()

        coVerify(exactly = 1) { client.requestApiConnection() }
        assertEquals("mock-model", repository.connection.first()?.model)
    }

    @Test
    fun `refresh waits for the page to be ready`() = runTest {
        val refresh = async { repository.refresh() }
        advanceTimeBy(1_000)
        coVerify(exactly = 0) { client.requestApiConnection() }

        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        advanceTimeBy(ApiConnectionRepositoryImpl.REFRESH_TIMEOUT_MS)
        refresh.await()

        coVerify(exactly = 1) { client.requestApiConnection() }
    }

    @Test
    fun `refresh ends after its timeout when the page never answers`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        coEvery { client.requestApiConnection() } returns true

        val refresh = async { repository.refresh() }
        advanceTimeBy(ApiConnectionRepositoryImpl.REFRESH_TIMEOUT_MS + 1)

        assertTrue(refresh.isCompleted)
    }

    @Test
    fun `refresh ends at once when the lease refuses the command`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        coEvery { client.requestApiConnection() } returns false

        repository.refresh()

        assertEquals(0L, testScheduler.currentTime)
    }

    @Test
    fun `generating follows the page`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"generationState","running":true}""")

        assertTrue(repository.generating.first())
    }
}
