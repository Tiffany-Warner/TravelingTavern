package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class TokenCounterImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val counter = TokenCounterImpl(bridge, client)

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    private fun answer(requestId: String, count: Int): Boolean {
        bridge.onRawMessage("""{"v":1,"type":"tokenCount","requestId":"$requestId","count":$count}""")
        return true
    }

    @Test
    fun `the count is the one answered to its own request`() = runTest {
        coEvery { client.countTokens(any(), "hello") } coAnswers {
            answer("another", 99)
            answer(firstArg(), 2)
        }

        assertEquals(2, counter.count("hello"))
    }

    @Test
    fun `no answer in time is null`() = runTest {
        coEvery { client.countTokens(any(), any()) } returns true

        val silent = async { counter.count("nobody answers") }
        advanceTimeBy(TokenCounterImpl.TIMEOUT + 1.milliseconds)

        assertNull(silent.await())
    }

    @Test
    fun `a refused count is null at once`() = runTest {
        coEvery { client.countTokens(any(), any()) } returns false

        assertNull(counter.count("hello"))
        assertEquals(0, currentTime)
    }
}
