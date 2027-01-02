package com.tiffles.travelingtavern.ui.components

import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class PicturesReaderTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val page = FakePageRepository()
    private val outOfReach = PicturesProblem.NotConnected(PageError.Unreachable)

    private var problem: PicturesProblem? = null
    private var reads = 0
    private var gate: CompletableDeferred<Unit>? = null
    private var isChanging = false
    private var status = PicturesStatus()

    private fun TestScope.reader() = PicturesReader(backgroundScope, page, { isChanging }) {
        reads++
        gate?.await()
        problem
    }.also { backgroundScope.launch(dispatcher) { it.status.collect { now -> status = now } } }

    @Test
    fun `while nothing answers it is read again after 5, 10, 20 and then every 30 seconds`() = runTest(dispatcher) {
        problem = outOfReach
        reader().onShown()
        assertEquals(1, reads)
        var expected = 1
        listOf(5, 10, 20, 30, 30, 30).forEach { wait ->
            // Not yet what is due at that very moment.
            advanceTimeBy(wait.seconds)
            assertEquals("before $wait s", expected, reads)
            runCurrent()
            assertEquals("after $wait s", ++expected, reads)
            assertEquals(PicturesStatus(outOfReach), status)
        }
        problem = null
        advanceTimeBy(31.seconds)
        assertEquals(PicturesStatus(), status)
        val done = reads
        advanceTimeBy(120.seconds)
        assertEquals(done, reads)
    }

    @Test
    fun `an error answer is not asked for again`() = runTest(dispatcher) {
        listOf(PicturesProblem.NotLoaded, PicturesProblem.NotConnected(PageError.AuthFailed)).forEach {
            problem = it
            reads = 0
            reader().onShown()
            advanceTimeBy(120.seconds)
            assertEquals(1, reads)
            assertEquals(it, status.problem)
        }
    }

    @Test
    fun `hiding the page stops the repeated reading, and showing it again reads at once`() = runTest(dispatcher) {
        problem = outOfReach
        val reader = reader()
        reader.onShown()
        reader.onHidden()
        advanceTimeBy(120.seconds)
        assertEquals(1, reads)

        // A read on its way goes on, and none follows.
        gate = CompletableDeferred()
        reader.onShown()
        assertTrue(status.isConnecting)
        reader.onHidden()
        gate?.complete(Unit)
        advanceTimeBy(120.seconds)
        assertEquals(2, reads)
        assertEquals(PicturesStatus(outOfReach), status)
    }

    @Test
    fun `Retry shows connecting at once, and tapping it again doesn't start a second read`() = runTest(dispatcher) {
        problem = outOfReach
        val reader = reader()
        reader.onShown()
        gate = CompletableDeferred()
        repeat(3) { reader.retry() }
        assertEquals(2, reads)
        assertEquals(PicturesStatus(isConnecting = true), status)
        advanceTimeBy(1.seconds)
        gate?.complete(Unit)
        assertEquals(PicturesStatus(outOfReach), status)

        // One that began by itself doesn't show, until the tap.
        gate = CompletableDeferred()
        advanceTimeBy(6.seconds)
        assertEquals(3, reads)
        assertFalse(status.isConnecting)
        reader.retry()
        assertTrue(status.isConnecting)
        problem = null
        gate?.complete(Unit)
        assertEquals(3, reads)
        assertEquals(PicturesStatus(), status)
    }

    @Test
    fun `Retry shows connecting for a moment even when the read fails at once`() = runTest(dispatcher) {
        problem = outOfReach
        val reader = reader()
        reader.onShown()
        reader.retry()
        advanceTimeBy(400.milliseconds)
        assertTrue(status.isConnecting)
        advanceTimeBy(200.milliseconds)
        assertEquals(PicturesStatus(outOfReach), status)
    }

    @Test
    fun `the list isn't read while a change runs, but after it if a read was asked for meanwhile`() = runTest(dispatcher) {
        val reader = reader()
        fun change(during: () -> Unit) {
            isChanging = true
            reader.onChangeStarts()
            during()
            isChanging = false
            reader.onChangeEnds()
        }
        reader.onShown()
        change {}
        assertEquals("nothing to find out", 1, reads)
        change { reader.onShown() }
        assertEquals(2, reads)
        change { reader.readAfterChange() }
        assertEquals(3, reads)
        problem = outOfReach
        reader.onShown()
        change {
            reader.retry()
            advanceTimeBy(120.seconds)
            assertEquals(4, reads)
        }
        assertEquals(5, reads)
        // A change that brought the list along is the answer.
        isChanging = true
        reader.onReadWithChange()
        assertNull(status.problem)
    }

    @Test
    fun `a SillyTavern page that wasn't reached is loaded again too, by Retry and after a wait`() = runTest(dispatcher) {
        val reader = reader()
        reader.onShown()
        page.pageState.value = PageState.Error(PageError.Unreachable)
        assertEquals(outOfReach, status.problem)
        assertEquals(0, page.retryCalls)
        advanceTimeBy(5.seconds + 1.milliseconds)
        assertEquals(1, page.retryCalls)
        gate = CompletableDeferred()
        page.pageState.value = PageState.Error(PageError.Unreachable)
        reader.retry()
        // It fails again while the list is waited for.
        page.pageState.value = PageState.Loading
        advanceTimeBy(1.seconds)
        page.pageState.value = PageState.Error(PageError.Unreachable)
        assertEquals(outOfReach, status.problem)
    }

    @Test
    fun `Retry loads a page with any error again`() = runTest(dispatcher) {
        gate = CompletableDeferred()
        listOf(PageError.HttpError(502), PageError.NotStarted, PageError.Unreachable).forEachIndexed { index, error ->
            page.pageState.value = PageState.Error(error)
            val reader = reader()
            reader.retry()
            assertEquals("$error", index + 1, page.retryCalls)
            assertTrue(status.isConnecting)
        }
    }

    @Test
    fun `Retry during a change shows connecting and reloads a failed page, but reads only after the change`() = runTest(dispatcher) {
        problem = outOfReach
        val reader = reader()
        reader.onShown()
        isChanging = true
        reader.onChangeStarts()
        assertEquals(outOfReach, status.problem)
        reader.retry()
        assertEquals(PicturesStatus(isConnecting = true), status)
        assertEquals(1, reads)
        page.pageState.value = PageState.Error(PageError.HttpError(502))
        reader.retry()
        assertEquals(1, page.retryCalls)
        problem = null
        page.pageState.value = PageState.Ready
        isChanging = false
        reader.onChangeEnds()
        assertEquals(2, reads)
        assertEquals(PicturesStatus(), status)

        page.pageState.value = PageState.Error(PageError.Unreachable)
        isChanging = true
        reader.onChangeStarts()
        assertEquals(2, page.retryCalls)
    }

    @Test
    fun `a page that failed during a change is loaded again once the change ends`() = runTest(dispatcher) {
        val reader = reader()
        reader.onShown()
        isChanging = true
        reader.onChangeStarts()
        page.pageState.value = PageState.Error(PageError.Unreachable)
        isChanging = false
        reader.onChangeEnds()
        assertEquals(1, page.retryCalls)
        assertEquals(2, reads)
    }

    @Test
    fun `a page that needs setup isn't reloaded by itself, and the list is read once a new page is ready`() = runTest(dispatcher) {
        page.pageState.value = PageState.Error(PageError.SetupNeeded)
        val reader = reader()
        reader.onShown()
        advanceTimeBy(120.seconds)
        assertEquals(0, page.retryCalls)
        assertEquals(PicturesProblem.NotConnected(PageError.SetupNeeded), status.problem)
        page.pageState.value = PageState.Ready
        page.pageReady.emit(Unit)
        assertEquals(PicturesStatus(), status)
    }
}
