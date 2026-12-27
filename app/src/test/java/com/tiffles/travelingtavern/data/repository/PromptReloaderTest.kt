package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJob
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReloadWait
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PromptReloaderTest {

    private val lease = LeaseStateStore(appLeaseVersion = 1)
    private val bridge = BridgeRepository(lease)
    private val client: BridgeClient = mockk(relaxed = true)
    private val memoryBooks = FakeMemoryBooksRepository()
    private val page = FakePageRepository()

    /** What the page answers to each `awaitReloadable`: reasons it waits for first, then whether it answers reloadable. */
    private var pageWaits = emptyList<String>()
    private var pageAnswers = true
    private var checks = 0

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
        coEvery { client.awaitReloadable(any()) } answers {
            checks++
            val id = firstArg<String>()
            pageWaits.forEach { bridge.onRawMessage("""{"v":1,"type":"reloadWaiting","requestId":"$id","reason":"$it"}""") }
            if (pageAnswers) bridge.onRawMessage("""{"v":1,"type":"reloadable","requestId":"$id"}""")
            true
        }
        ready()
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    private fun ready() = bridge.onRawMessage("""{"v":1,"type":"ready"}""")

    private fun generating(running: Boolean) = bridge.onRawMessage("""{"v":1,"type":"generationState","running":$running}""")

    private fun TestScope.reloader() = PromptReloader(bridge, client, memoryBooks, page, lease, backgroundScope)

    private fun TestScope.settle() {
        advanceTimeBy(PromptReloader.SETTLE.inWholeMilliseconds + 1)
        runCurrent()
    }

    @Test
    fun `with nothing running the page reloads once, after the settle time`() = runTest {
        val reloader = reloader()
        reloader.request()
        runCurrent()
        assertEquals(PromptReload.Pending, reloader.state.value)
        assertEquals(0, page.reloadPageCalls)
        settle()
        assertEquals(1, page.reloadPageCalls)
        assertEquals(PromptReload.Idle, reloader.state.value)
    }

    @Test
    fun `several saves close together make one reload`() = runTest {
        val reloader = reloader()
        repeat(3) {
            reloader.request()
            advanceTimeBy(500)
        }
        settle()
        assertEquals(1, page.reloadPageCalls)
    }

    @Test
    fun `a running reply holds the reload until it ends`() = runTest {
        generating(true)
        val reloader = reloader()
        reloader.request()
        settle()
        assertEquals(PromptReload.Waiting(PromptReloadWait.Reply), reloader.state.value)
        assertEquals(0, checks)
        generating(false)
        runCurrent()
        assertEquals(1, page.reloadPageCalls)
    }

    @Test
    fun `a memory being made and an open review hold it too`() = runTest {
        memoryBooks.jobs.value = listOf(mockk<MemoryJob> { every { state } returns MemoryJobState.Making })
        val reloader = reloader()
        reloader.request()
        settle()
        assertEquals(PromptReload.Waiting(PromptReloadWait.Memory), reloader.state.value)

        memoryBooks.preview.value = mockk<MemoryPreview>(relaxed = true)
        memoryBooks.jobs.value = emptyList()
        runCurrent()
        assertEquals(PromptReload.Waiting(PromptReloadWait.Review), reloader.state.value)
        assertEquals(0, page.reloadPageCalls)

        memoryBooks.preview.value = null
        runCurrent()
        assertEquals(1, page.reloadPageCalls)
    }

    @Test
    fun `the page's own wait shows its reason and the reload follows its answer`() = runTest {
        pageWaits = listOf("picture", "edit")
        pageAnswers = false
        val reloader = reloader()
        val shown = mutableListOf<PromptReload>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { reloader.state.collect { shown += it } }
        reloader.request()
        settle()
        assertTrue(PromptReload.Waiting(PromptReloadWait.Picture) in shown)
        assertEquals(PromptReload.Waiting(PromptReloadWait.Edit), reloader.state.value)
        assertEquals(0, page.reloadPageCalls)

        bridge.onRawMessage("""{"v":1,"type":"reloadable","requestId":"rl1"}""")
        runCurrent()
        assertEquals(1, page.reloadPageCalls)
    }

    @Test
    fun `a page that isn't ready isn't reloaded, its next load is enough`() = runTest {
        bridge.onPageStarted()
        val reloader = reloader()
        reloader.request()
        settle()
        assertEquals(PromptReload.NextLoad, reloader.state.value)
        ready()
        runCurrent()
        assertEquals(PromptReload.Idle, reloader.state.value)
        assertEquals(0, page.reloadPageCalls)
        assertEquals(0, checks)
    }

    @Test
    fun `a parked page isn't reloaded and the line clears, Use here reloads it`() = runTest {
        lease.onLeaseState(
            BridgeMessage.LeaseState(state = "parked", reason = "other", pageId = "t1.l1", epoch = 3L, busy = false, connected = true, origin = "http://192.0.2.1:8000")
        )
        val reloader = reloader()
        reloader.request()
        settle()
        assertEquals(PromptReload.Idle, reloader.state.value)
        assertEquals(0, page.reloadPageCalls)
    }

    @Test
    fun `a reload that ends on an error page clears the line, Retry reloads it`() = runTest {
        val gate = CompletableDeferred<Boolean>()
        page.reloadGate = gate
        val reloader = reloader()
        reloader.request()
        settle()
        bridge.onPageStarted()
        gate.complete(false)
        runCurrent()
        assertEquals(PromptReload.NextLoad, reloader.state.value)
        page.pageState.value = PageState.Error(PageError.Unreachable)
        runCurrent()
        assertEquals(PromptReload.Idle, reloader.state.value)
    }

    @Test
    fun `a fresh page during the page's wait needs no reload`() = runTest {
        pageAnswers = false
        val reloader = reloader()
        reloader.request()
        settle()
        ready()
        runCurrent()
        assertEquals(PromptReload.Idle, reloader.state.value)
        assertEquals(0, page.reloadPageCalls)
    }

    @Test
    fun `a reload past the page-ready bound ends when the slow page is ready`() = runTest {
        val gate = CompletableDeferred<Boolean>()
        page.reloadGate = gate
        val reloader = reloader()
        reloader.request()
        settle()
        assertEquals(PromptReload.Reloading, reloader.state.value)
        bridge.onPageStarted()
        gate.complete(false)
        runCurrent()
        assertEquals(PromptReload.NextLoad, reloader.state.value)
        ready()
        runCurrent()
        assertEquals(PromptReload.Idle, reloader.state.value)
        assertEquals(1, page.reloadPageCalls)
    }

    @Test
    fun `a save after an unfinished reload shows Pending again and reloads again`() = runTest {
        bridge.onPageStarted()
        val reloader = reloader()
        reloader.request()
        settle()
        assertEquals(PromptReload.NextLoad, reloader.state.value)
        ready()
        runCurrent()
        reloader.request()
        assertEquals(PromptReload.Pending, reloader.state.value)
        settle()
        assertEquals(1, page.reloadPageCalls)
    }

    @Test
    fun `a second save while the reload waits for a reply keeps showing that wait`() = runTest {
        generating(true)
        val reloader = reloader()
        reloader.request()
        settle()
        reloader.request()
        assertEquals(PromptReload.Waiting(PromptReloadWait.Reply), reloader.state.value)
    }

    @Test
    fun `a page whose own check failed isn't reloaded and the line clears`() = runTest {
        pageAnswers = false
        pageWaits = listOf("failed")
        val reloader = reloader()
        reloader.request()
        settle()
        assertEquals(PromptReload.Idle, reloader.state.value)
        assertEquals(0, page.reloadPageCalls)
    }

    @Test
    fun `an unknown wait reason is ignored and the answer still reloads`() = runTest {
        pageWaits = listOf("something-new")
        val reloader = reloader()
        reloader.request()
        settle()
        assertEquals(1, page.reloadPageCalls)
    }
}
