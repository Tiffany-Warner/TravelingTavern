package com.tiffles.travelingtavern.data.session

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlin.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoginRefusalReloadTest {

    private var appLoads = 1
    private var pageReady = true
    private var reloads = 0
    private val leaseStates = MutableStateFlow<BridgeMessage.LeaseState?>(null)
    private var read: LeaseFileRead = LeaseFileRead.Refused(401)
    private var reads = 0

    @Before
    fun mockLog() {
        mockkStatic(Log::class)
        every { Log.i(any(), any()) } returns 0
    }

    @After
    fun unmockLog() {
        unmockkStatic(Log::class)
    }

    private fun TestScope.recovery() = LoginRefusalReload(
        appLoads = { appLoads },
        pageReady = { pageReady },
        reload = { reloads++ },
        leaseStates = leaseStates,
        reader = object : LeaseFileReader {
            override suspend fun read(origin: String, limit: Duration): LeaseFileRead {
                reads++
                return read
            }
        },
        scope = backgroundScope
    )

    private fun parked(reason: String) = BridgeMessage.LeaseState(
        state = "parked",
        reason = reason,
        pageId = "t1.l1",
        epoch = 3,
        busy = false,
        connected = false,
        origin = "http://192.0.2.1:8000"
    )

    @Test
    fun `a refused read reloads a ready page once`() = runTest {
        val recovery = recovery()

        assertTrue(recovery.onRefused(401))
        assertEquals(1, reloads)
    }

    @Test
    fun `at most one reload per load the app started, whatever comes back`() = runTest {
        val recovery = recovery()
        recovery.onRefused(401)

        assertFalse(recovery.onRefused(401))
        assertFalse(recovery.onRefused(403))
        assertEquals(1, reloads)
    }

    @Test
    fun `a new load the app starts allows one more reload`() = runTest {
        val recovery = recovery()
        recovery.onRefused(403)

        appLoads++
        assertTrue(recovery.onRefused(403))
        assertEquals(2, reloads)
    }

    @Test
    fun `a page that already failed isn't reloaded`() = runTest {
        pageReady = false

        assertFalse(recovery().onRefused(401))
        assertEquals(0, reloads)
    }

    @Test
    fun `the page's own unreadable report while ready reads once and reloads when refused`() =
        runTest(UnconfinedTestDispatcher()) {
            recovery().start()

            leaseStates.value = parked("unreadable")

            assertEquals(1, reads)
            assertEquals(1, reloads)
        }

    @Test
    fun `the page isn't reloaded when the login wasn't refused or the page had already failed`() =
        runTest(UnconfinedTestDispatcher()) {
            read = LeaseFileRead.Unreadable
            recovery().start()
            leaseStates.value = parked("unreadable")
            assertEquals(0, reloads)

            pageReady = false
            read = LeaseFileRead.Refused(401)
            leaseStates.value = parked("held")
            leaseStates.value = parked("unreadable").copy(epoch = 4)
            assertEquals(1, reads)
            assertEquals(0, reloads)
        }
}
