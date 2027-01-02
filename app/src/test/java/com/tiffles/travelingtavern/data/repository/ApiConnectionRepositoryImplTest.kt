package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.ApiConnectInput
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiActionOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnectOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnectRequest
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiModel
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiStatus
import com.tiffles.travelingtavern.domain.model.apiconnections.TestMessageOutcome
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `the connection is unknown until the page reports it`() = runTest {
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

        assertEquals("doesn't wait for its time limit", 0L, currentTime)
        coVerify(exactly = 1) { client.requestApiConnection() }
        assertEquals("mock-model", repository.connection.first()?.model)
    }

    @Test
    fun `refresh waits for the page to be ready`() = runTest {
        val refresh = async { repository.refresh() }
        advanceTimeBy(1_000)
        coVerify(exactly = 0) { client.requestApiConnection() }

        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        advanceTimeBy(ApiConnectionRepositoryImpl.REFRESH_TIMEOUT)
        refresh.await()

        coVerify(exactly = 1) { client.requestApiConnection() }
    }

    @Test
    fun `refresh ends after its timeout when the page never answers`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        coEvery { client.requestApiConnection() } returns true

        val refresh = async { repository.refresh() }
        advanceTimeBy(ApiConnectionRepositoryImpl.REFRESH_TIMEOUT + 1.milliseconds)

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
    fun `whether a reply is being written comes from the page`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"generationState","running":true}""")

        assertTrue(repository.generating.first())
    }

    private val request = ApiConnectRequest(api = "openai", source = "openrouter", key = "sk-test")

    @Test
    fun `connect matches its answer by request id and maps each outcome`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        val outcomes = mapOf(
            "connected" to ApiConnectOutcome.Connected,
            "notConnected" to ApiConnectOutcome.NotConnected,
            "keyFailed" to ApiConnectOutcome.KeyFailed,
            "failed" to ApiConnectOutcome.Failed,
            "unsupported" to ApiConnectOutcome.Failed
        )
        outcomes.forEach { (sent, expected) ->
            coEvery { client.connectApi(any(), any()) } answers {
                val id = firstArg<String>()
                bridge.onRawMessage("""{"v":1,"type":"apiConnectResult","requestId":"other","outcome":"connected","connected":true}""")
                bridge.onRawMessage("""{"v":1,"type":"apiConnectResult","requestId":"$id","outcome":"$sent","connected":false}""")
                true
            }
            assertEquals(sent, expected, repository.connect(request))
        }
    }

    @Test
    fun `connect passes the request on to the page, key included`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        val input = slot<ApiConnectInput>()
        coEvery { client.connectApi(any(), capture(input)) } returns false

        repository.connect(request)

        assertEquals("sk-test", input.captured.key)
        assertEquals("openrouter", input.captured.source)
    }

    @Test
    fun `a refused connect sends nothing and says Refused at once`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        coEvery { client.connectApi(any(), any()) } returns false

        assertEquals(ApiConnectOutcome.Refused, repository.connect(request))
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test
    fun `connect gives up after 20 s without an answer`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        coEvery { client.connectApi(any(), any()) } returns true

        val result = async { repository.connect(request) }
        advanceTimeBy(ApiConnectionRepositoryImpl.CONNECT_TIMEOUT + 1.milliseconds)

        assertEquals(ApiConnectOutcome.Failed, result.await())
    }

    @Test
    fun `setAutoConnect succeeds only on an ok answer and times out after 10 s`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        coEvery { client.setAutoConnect(any(), true) } answers {
            bridge.onRawMessage("""{"v":1,"type":"apiResult","requestId":"${firstArg<String>()}","ok":true}""")
            true
        }
        coEvery { client.setAutoConnect(any(), false) } answers {
            bridge.onRawMessage("""{"v":1,"type":"apiResult","requestId":"${firstArg<String>()}","ok":false}""")
            true
        }
        assertTrue(repository.setAutoConnect(true).isSuccess)
        assertTrue(repository.setAutoConnect(false).isFailure)

        coEvery { client.setAutoConnect(any(), any()) } returns true
        val late = async { repository.setAutoConnect(true) }
        advanceTimeBy(ApiConnectionRepositoryImpl.ACTION_TIMEOUT + 1.milliseconds)
        assertTrue(late.await().isFailure)
    }

    @Test
    fun `the models come from the page's list, and the read fails without one`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        coEvery { client.requestApiModels(any()) } answers {
            bridge.onRawMessage(
                """{"v":1,"type":"apiModels","requestId":"${firstArg<String>()}","ok":true,""" +
                    """"models":[{"id":"vendor/a","name":"Vendor: A"},{"id":"b","name":""}]}"""
            )
            true
        }
        assertEquals(listOf(ApiModel("vendor/a", "Vendor: A"), ApiModel("b", "b")), repository.models().getOrThrow())

        coEvery { client.requestApiModels(any()) } answers {
            bridge.onRawMessage("""{"v":1,"type":"apiModels","requestId":"${firstArg<String>()}","ok":false}""")
            true
        }
        assertTrue(repository.models().isFailure)
    }

    @Test
    fun `setModel maps picked, failed and refused`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        coEvery { client.setModel(any(), "a") } answers {
            bridge.onRawMessage("""{"v":1,"type":"apiResult","requestId":"${firstArg<String>()}","ok":true}""")
            true
        }
        coEvery { client.setModel(any(), "b") } answers {
            bridge.onRawMessage("""{"v":1,"type":"apiResult","requestId":"${firstArg<String>()}","ok":false}""")
            true
        }

        assertEquals(ApiActionOutcome.Done, repository.setModel("a"))
        assertEquals(ApiActionOutcome.Failed, repository.setModel("b"))

        coEvery { client.setModel(any(), "c") } returns false
        assertEquals(ApiActionOutcome.Refused, repository.setModel("c"))
    }

    @Test
    fun `testMessage maps answered, no answer, refused and timeout`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        listOf(true to TestMessageOutcome.Answered, false to TestMessageOutcome.NoAnswer).forEach { (ok, expected) ->
            coEvery { client.testMessage(any()) } answers {
                bridge.onRawMessage("""{"v":1,"type":"apiResult","requestId":"${firstArg<String>()}","ok":$ok}""")
                true
            }
            assertEquals(expected, repository.testMessage())
        }

        coEvery { client.testMessage(any()) } returns false
        assertEquals(TestMessageOutcome.Refused, repository.testMessage())

        coEvery { client.testMessage(any()) } returns true
        val late = async { repository.testMessage() }
        advanceTimeBy(ApiConnectionRepositoryImpl.CONNECT_TIMEOUT + 1.milliseconds)
        assertEquals(TestMessageOutcome.NoAnswer, late.await())
    }

    @Test
    fun `profile commands map done, failed and refused, and the suggestion comes back`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        coEvery { client.updateProfile(any()) } answers {
            bridge.onRawMessage("""{"v":1,"type":"apiResult","requestId":"${firstArg<String>()}","ok":true}""")
            true
        }
        coEvery { client.deleteProfile(any(), any()) } answers {
            bridge.onRawMessage("""{"v":1,"type":"apiResult","requestId":"${firstArg<String>()}","ok":false}""")
            true
        }
        coEvery { client.renameProfile(any(), any(), any()) } returns false
        coEvery { client.requestProfileName(any()) } answers {
            bridge.onRawMessage("""{"v":1,"type":"apiResult","requestId":"${firstArg<String>()}","ok":true,"name":"custom m - Default"}""")
            true
        }

        assertEquals(ApiActionOutcome.Done, repository.updateProfile())
        assertEquals(ApiActionOutcome.Failed, repository.deleteProfile("p1"))
        assertEquals(ApiActionOutcome.Refused, repository.renameProfile("p1", "New"))
        assertEquals("custom m - Default", repository.suggestProfileName())
    }

    @Test
    fun `selecting a profile waits up to 20 s, the others 10 s`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        coEvery { client.selectProfile(any(), any()) } returns true
        coEvery { client.createProfile(any(), any()) } returns true

        val select = async { repository.selectProfile("p1") }
        val create = async { repository.createProfile("New") }
        advanceTimeBy(ApiConnectionRepositoryImpl.ACTION_TIMEOUT + 1.milliseconds)
        assertTrue(create.isCompleted)
        assertFalse(select.isCompleted)
        advanceTimeBy(ApiConnectionRepositoryImpl.CONNECT_TIMEOUT)

        assertEquals(ApiActionOutcome.Failed, select.await())
        assertEquals(ApiActionOutcome.Failed, create.await())
    }
}
