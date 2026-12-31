package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PageRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val holder: WebViewHolder = mockk(relaxed = true)
    private val repository = PageRepositoryImpl(bridge, holder)
    private val readyMessage = """{"v":1,"type":"ready"}"""

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
        bridge.onRawMessage(readyMessage)
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `reloadPage waits for the new page's ready, not the old page's`() = runTest {
        bridge.onRawMessage(readyMessage)
        assertTrue("the old page is still ready", bridge.isReady.value)

        val reloaded = async { repository.reloadPage() }
        runCurrent()

        verify(exactly = 1) { holder.retry() }
        assertTrue(reloaded.isActive)

        bridge.onRawMessage(readyMessage)
        assertTrue(reloaded.await())
    }

    @Test
    fun `reloadPage with no ready page within the bound is false`() = runTest {
        val reloaded = async { repository.reloadPage() }

        advanceTimeBy(PageRepositoryImpl.PAGE_READY_TIMEOUT + 1.milliseconds)

        assertEquals(false, reloaded.await())
    }

    @Test
    fun `pageReady emits on every ready, nothing for other messages`() = runTest {
        val seen = mutableListOf<Unit>()
        val job = launch { repository.pageReady.collect { seen += it } }
        runCurrent()

        bridge.onRawMessage(readyMessage)
        bridge.onRawMessage("""{"v":1,"type":"lorebooks","items":[]}""")
        bridge.onRawMessage(readyMessage)
        runCurrent()

        assertEquals(2, seen.size)
        job.cancel()
    }

    @Test
    fun `windowLeftOpen emits when the page says so, nothing for other messages`() = runTest {
        var told = 0
        val job = launch { repository.windowLeftOpen.collect { told++ } }
        runCurrent()

        bridge.onRawMessage(readyMessage)
        bridge.onRawMessage("""{"v":1,"type":"windowLeftOpen"}""")
        runCurrent()

        assertEquals(1, told)
        job.cancel()
    }
}
