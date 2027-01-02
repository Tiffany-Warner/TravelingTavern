package com.tiffles.travelingtavern.data.session

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.service.ReplyServiceController
import com.tiffles.travelingtavern.data.service.ReplyServiceWork
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.Base64

/** The background release, its retry, the order of things on return, and a reply in the background. */
@OptIn(ExperimentalCoroutinesApi::class)
class LeaseLifecycleTest {

    private val foreground = MutableStateFlow(false)
    private val store = LeaseStateStore(appLeaseVersion = 1)
    private val uploader = FakeUploader()
    private val client: BridgeClient = mockk(relaxed = true)
    private val backoffs = mutableListOf<Duration>()
    private val replyService = FakeReplyService()
    private val reader = FakeReader()
    private val returnCheck = ReturnCheck()

    /** What happened, in order: `stop` (the interrupt's Stop), `upload`, `serviceStopped`. */
    private val events = mutableListOf<String>()

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.i(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        coEvery { client.setAppState(any(), any()) } returns true
        coEvery { client.interruptReply() } answers {
            events += "stop"
            true
        }
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    private fun TestScope.lifecycle() = LeaseLifecycle(
        isForeground = foreground,
        store = store,
        uploader = uploader,
        client = client,
        replyService = replyService,
        reader = reader,
        returnCheck = returnCheck,
        scope = backgroundScope,
        now = { Instant.parse("2026-11-21T10:00:00.123456Z") },
        backoff = { (100 + backoffs.size * 50).milliseconds.also { backoffs += it } }
    ).also { it.start(); runCurrent() }

    private fun report(state: String = "holder", reason: String? = null, epoch: Long? = 4L, busy: Boolean = false) =
        store.onLeaseState(
            BridgeMessage.LeaseState(
                state = state,
                reason = reason,
                pageId = "t1.l1",
                epoch = epoch,
                busy = busy,
                connected = true,
                origin = "http://192.0.2.1:8000"
            )
        )

    /** The page parks as `fileNotLoaded`, still holder in the lease file; [busy] as it reports. */
    private fun fileNotLoaded(busy: Boolean) = report(state = "parked", reason = "fileNotLoaded", busy = busy)

    /** Started, then to the background. */
    private fun TestScope.goBackground() {
        foreground.value = true
        runCurrent()
        foreground.value = false
        runCurrent()
    }

    /** Started, then a reply starts in the foreground (the service starts if it can). */
    private fun TestScope.replyInForeground(): LeaseLifecycle {
        val lifecycle = lifecycle()
        foreground.value = true
        runCurrent()
        report(busy = false)
        report(busy = true)
        runCurrent()
        return lifecycle
    }

    /** After Stop: the page reports `busy: false`, then SillyTavern's save completes (`chatSaved`). */
    private fun TestScope.replyEndsAndSaves() {
        report(busy = false)
        runCurrent()
        events += "saved"
        store.onChatSaved()
        runCurrent()
    }

    private fun TestScope.toBackground() {
        foreground.value = false
        runCurrent()
    }

    private fun TestScope.toForeground() {
        foreground.value = true
        runCurrent()
    }

    /**
     * The lease file as the return check and the pre-check read it: [results] in turn, then [after].
     * With [hangs], an unreadable read takes its whole limit (a connection that never answers).
     */
    private class FakeReader : LeaseFileReader {
        val results = ArrayDeque<LeaseFileRead>()
        var after: LeaseFileRead = LeaseFileRead.Found(holder = "t1.l1", epoch = 4L)
        var reads = 0
        var hangs = false
        val limits = mutableListOf<Duration>()

        override suspend fun read(origin: String, limit: Duration): LeaseFileRead {
            reads++
            limits += limit
            val read = results.removeFirstOrNull() ?: after
            if (hangs && read == LeaseFileRead.Unreadable) delay(limit)
            return read
        }
    }

    private inner class FakeUploader : ReleaseUploader {
        val calls = mutableListOf<Pair<String, String>>()
        var results = ArrayDeque<Boolean>()
        var gate: CompletableDeferred<Boolean>? = null
        var isCancelled = false

        override suspend fun upload(origin: String, body: String): Boolean {
            calls += origin to body
            events += "upload"
            gate?.let {
                try {
                    return it.await()
                } catch (e: CancellationException) {
                    isCancelled = true
                    throw e
                }
            }
            return results.removeFirstOrNull() ?: true
        }
    }

    // -- Who releases

    @Test
    fun `a holder releases on going to the background`() = runTest {
        lifecycle()
        report()
        goBackground()

        assertEquals(1, uploader.calls.size)
        assertEquals("http://192.0.2.1:8000", uploader.calls.single().first)
    }

    @Test
    fun `a parked page doesn't release`() = runTest {
        lifecycle()
        report(state = "parked", reason = "held", epoch = null)
        goBackground()

        assertTrue(uploader.calls.isEmpty())
    }

    @Test
    fun `protection off is never treated as holder, so nothing is released`() = runTest {
        lifecycle()
        store.onLeaseState(
            BridgeMessage.LeaseState(
                state = "off",
                reason = null,
                pageId = null,
                epoch = null,
                busy = false,
                connected = false,
                origin = "http://192.0.2.1:8000",
                actions = listOf("turnProtectionOn")
            )
        )
        goBackground()

        assertTrue(uploader.calls.isEmpty())
    }

    @Test
    fun `the lease isn't released before the page reports, or when protection is off`() = runTest {
        lifecycle()
        goBackground()
        store.onContinueWithoutProtection()
        foreground.value = true
        runCurrent()
        foreground.value = false
        runCurrent()

        assertTrue(uploader.calls.isEmpty())
    }

    @Test
    fun `a failed pre-check counts as parked`() = runTest {
        lifecycle()
        report()
        store.onPreCheckFailed(ParkReason.Lost)
        goBackground()

        assertTrue(uploader.calls.isEmpty())
    }

    @Test
    fun `the first start is not a background`() = runTest {
        report()
        lifecycle()

        assertTrue(uploader.calls.isEmpty())
        coVerify(exactly = 1) { client.setAppState(false, any()) }
    }

    // -- The marker

    @Test
    fun `the body is the upload of the marker naming the last pair`() = runTest {
        lifecycle()
        report(epoch = 7)
        goBackground()

        val upload = Json.parseToJsonElement(uploader.calls.single().second) as JsonObject
        assertEquals(setOf("name", "data"), upload.keys)
        assertEquals("tt-session-release.json", upload["name"]!!.jsonPrimitive.content)
        val marker = Json.parseToJsonElement(String(Base64.getDecoder().decode(upload["data"]!!.jsonPrimitive.content), Charsets.UTF_8)) as JsonObject
        assertEquals(setOf("format", "holder", "epoch", "releasedAt"), marker.keys)
        assertEquals("1", marker["format"]!!.jsonPrimitive.content)
        assertEquals("t1.l1", marker["holder"]!!.jsonPrimitive.content)
        assertEquals("7", marker["epoch"]!!.jsonPrimitive.content)
        assertTrue(marker["releasedAt"]!!.jsonPrimitive.isString)
        assertEquals("2026-11-21T10:00:00.123Z", marker["releasedAt"]!!.jsonPrimitive.content)
    }

    // -- Bounded retry

    @Test
    fun `a failed upload is retried after the backoff, at most 3 attempts in total`() = runTest {
        uploader.results = ArrayDeque(listOf(false, false, false, false))
        lifecycle()
        report()
        goBackground()
        assertEquals(1, uploader.calls.size)

        advanceTimeBy(99)
        runCurrent()
        assertEquals(1, uploader.calls.size)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(2, uploader.calls.size)

        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(3, uploader.calls.size)
        assertEquals(listOf(100.milliseconds, 150.milliseconds), backoffs)
    }

    @Test
    fun `the backoff is random between 100 and 200 ms`() {
        val random = kotlin.random.Random(42)
        val values = List(500) { releaseBackoff(random).inWholeMilliseconds }
        assertTrue(values.all { it in 100L..200L })
        assertTrue(values.min() < 110 && values.max() > 190)
    }

    @Test
    fun `a success stops the retries`() = runTest {
        uploader.results = ArrayDeque(listOf(false, true))
        lifecycle()
        report()
        goBackground()
        advanceTimeBy(10_000)
        runCurrent()

        assertEquals(2, uploader.calls.size)
    }

    // -- Return

    @Test
    fun `onForeground is called on return, before setAppState(true)`() = runTest {
        lifecycle()
        report()
        goBackground()
        foreground.value = true
        runCurrent()

        coVerifyOrder {
            client.onForeground()
            client.setAppState(true, any())
        }
    }

    @Test
    fun `onForeground is called on return even when nothing was released`() = runTest {
        lifecycle()
        report(state = "parked", reason = "held", epoch = null)
        goBackground()
        foreground.value = true
        runCurrent()

        coVerify(exactly = 1) { client.onForeground() }
    }

    @Test
    fun `on return the lease is read again while unreadable, then onForeground`() = runTest {
        lifecycle()
        report()
        goBackground()
        reader.results += listOf(LeaseFileRead.Unreadable, LeaseFileRead.Unreadable)
        val before = reader.reads

        foreground.value = true
        runCurrent()
        advanceTimeBy(1_999)

        assertEquals(2, reader.reads - before)
        coVerify(exactly = 0) { client.onForeground() }

        advanceTimeBy(2)
        runCurrent()

        assertEquals(3, reader.reads - before)
        coVerify(exactly = 1) { client.onForeground() }
        assertTrue(store.status.value is LeaseStatus.Holder)
        coVerifyOrder {
            client.onForeground()
            client.setAppState(true, any())
        }
    }

    @Test
    fun `a lease still unreadable after 30 s goes on to onForeground`() = runTest {
        lifecycle()
        report()
        goBackground()
        reader.after = LeaseFileRead.Unreadable

        foreground.value = true
        runCurrent()
        advanceTimeBy(29_999)
        coVerify(exactly = 0) { client.onForeground() }

        advanceTimeBy(2)
        runCurrent()
        coVerify(exactly = 1) { client.onForeground() }
    }

    @Test
    fun `return-check reads that hang hit their 2 s limit and are tried again, then one onForeground`() = runTest {
        lifecycle()
        report()
        goBackground()
        reader.hangs = true
        reader.results += List(4) { LeaseFileRead.Unreadable }
        val statuses = mutableListOf<LeaseStatus>()
        backgroundScope.launch { store.status.collect { statuses += it } }
        runCurrent()
        reader.limits.clear()

        foreground.value = true
        runCurrent()
        // Four reads of 2 s each, 1 s apart: the fifth starts at 12 s and finds the pair.
        advanceTimeBy(11_999)
        coVerify(exactly = 0) { client.onForeground() }

        advanceTimeBy(2)
        runCurrent()

        assertEquals(List(5) { 2.seconds }, reader.limits)
        coVerify(exactly = 1) { client.onForeground() }
        assertFalse(statuses.any { it is LeaseStatus.Parked })
    }

    @Test
    fun `return-check reads that hang for the whole window go on to onForeground at its end`() = runTest {
        lifecycle()
        report()
        goBackground()
        reader.hangs = true
        reader.after = LeaseFileRead.Unreadable
        val before = reader.reads

        foreground.value = true
        runCurrent()
        advanceTimeBy(29_999)
        coVerify(exactly = 0) { client.onForeground() }

        advanceTimeBy(2)
        runCurrent()

        // A read every 3 s (2 s hang, 1 s apart); one may start just as the window ends.
        assertTrue(reader.reads - before in 10..11)
        coVerify(exactly = 1) { client.onForeground() }
    }

    @Test
    fun `setAppState(true) goes as a return command after onForeground`() = runTest {
        lifecycle()
        report()
        goBackground()

        foreground.value = true
        runCurrent()

        coVerify(exactly = 1) { client.setAppState(true, CommandOrigin.Return) }
        coVerify(exactly = 1) { client.setAppState(true, CommandOrigin.App) } // the first start's only
    }

    @Test
    fun `a refused return setAppState(true) is sent again once at the next holder report`() = runTest {
        lifecycle()
        report()
        goBackground()
        coEvery { client.setAppState(true, CommandOrigin.Return) } returns false

        foreground.value = true
        runCurrent()
        coVerify(exactly = 1) { client.setAppState(true, CommandOrigin.App) } // the first start's only

        report(state = "parked", reason = "unreadable", epoch = null)
        runCurrent()
        coVerify(exactly = 1) { client.setAppState(true, CommandOrigin.App) } // the first start's only

        report()
        runCurrent()
        report()
        runCurrent()
        coVerify(exactly = 2) { client.setAppState(true, CommandOrigin.App) }
    }

    @Test
    fun `a refused return setAppState(true) isn't sent again after going back to the background`() = runTest {
        lifecycle()
        report()
        goBackground()
        coEvery { client.setAppState(true, CommandOrigin.Return) } returns false
        foreground.value = true
        runCurrent()

        toBackground()
        report()
        runCurrent()

        coVerify(exactly = 1) { client.setAppState(true, CommandOrigin.App) } // the first start's only
    }

    @Test
    fun `a return command whose pre-check finds the lease unreadable right after the check doesn't park`() = runTest {
        val gate = LeaseGate(store, reader, refusalReload = { false }, clock = { currentTime })
        lifecycle()
        report()
        goBackground()
        reader.after = LeaseFileRead.Unreadable
        val statuses = mutableListOf<LeaseStatus>()
        backgroundScope.launch { store.status.collect { statuses += it } }
        runCurrent()

        // Stands in for CharacterRepositoryImpl.onAppReturned(), which runs right after the check.
        var answer: LeaseCheck? = null
        backgroundScope.launch {
            assertTrue(returnCheck.await(60.seconds))
            answer = gate.check(CommandOrigin.Return)
        }
        foreground.value = true
        runCurrent()
        advanceTimeBy(30_001)
        runCurrent()

        assertEquals(LeaseCheck.Refused, answer)
        assertFalse(statuses.any { it is LeaseStatus.Parked })
        coVerify(exactly = 1) { client.onForeground() }
    }

    @Test
    fun `a readable lease on return goes on at once`() = runTest {
        lifecycle()
        report()
        goBackground()
        val before = reader.reads

        foreground.value = true
        runCurrent()

        assertEquals(1, reader.reads - before)
        coVerify(exactly = 1) { client.onForeground() }
    }

    @Test
    fun `another pair, missing, refused or unknown format is not read again`() = runTest {
        lifecycle()
        report()
        val answers = listOf(
            LeaseFileRead.Found(holder = "t9.l9", epoch = 7L),
            LeaseFileRead.Missing,
            LeaseFileRead.Refused(403),
            LeaseFileRead.UnknownFormat
        )
        for (read in answers) {
            goBackground()
            reader.after = read
            val before = reader.reads

            foreground.value = true
            runCurrent()

            assertEquals(1, reader.reads - before)
        }
        coVerify(exactly = 4) { client.onForeground() }
    }

    @Test
    fun `with protection off the return doesn't read`() = runTest {
        lifecycle()
        report(state = "off", epoch = null)
        goBackground()

        foreground.value = true
        runCurrent()

        assertEquals(0, reader.reads)
        coVerify(exactly = 1) { client.onForeground() }
    }

    @Test
    fun `the return check starts only after a release in flight, then onForeground`() = runTest {
        lifecycle()
        report()
        val upload = CompletableDeferred<Boolean>()
        uploader.gate = upload
        goBackground()

        foreground.value = true
        runCurrent()
        assertEquals(0, reader.reads)
        coVerify(exactly = 0) { client.onForeground() }

        upload.complete(true)
        runCurrent()

        assertEquals(1, reader.reads)
        coVerify(exactly = 1) { client.onForeground() }
    }

    @Test
    fun `back in the background during the check, that return doesn't call onForeground`() = runTest {
        lifecycle()
        report()
        goBackground()
        reader.after = LeaseFileRead.Unreadable

        foreground.value = true
        runCurrent()
        advanceTimeBy(3_000)
        foreground.value = false
        runCurrent()
        advanceTimeBy(30_000)
        runCurrent()

        coVerify(exactly = 0) { client.onForeground() }
        coVerify(exactly = 1) { client.setAppState(true, any()) } // the first start's only

        // The next return runs its own check and onForeground, after the queued setAppState(false).
        reader.after = LeaseFileRead.Found(holder = "t1.l1", epoch = 4L)
        foreground.value = true
        runCurrent()

        coVerify(exactly = 1) { client.onForeground() }
        coVerifyOrder {
            client.setAppState(false, any())
            client.onForeground()
            client.setAppState(true, any())
        }
    }

    @Test
    fun `back in the background during the check ends it at its next read, so setAppState(false) isn't held`() = runTest {
        lifecycle()
        report()
        goBackground()
        reader.after = LeaseFileRead.Unreadable
        foreground.value = true
        runCurrent()
        advanceTimeBy(3_500)

        foreground.value = false
        runCurrent()
        val readsAtBackground = reader.reads
        advanceTimeBy(1_000)
        runCurrent()

        coVerify(exactly = 3) { client.setAppState(false, any()) } // the start, the first background, this one
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(readsAtBackground, reader.reads)
        coVerify(exactly = 0) { client.onForeground() }
    }

    @Test
    fun `without a lease report the return doesn't read`() = runTest {
        lifecycle()
        goBackground()

        foreground.value = true
        runCurrent()

        assertEquals(0, reader.reads)
        coVerify(exactly = 1) { client.onForeground() }
    }

    @Test
    fun `an app command sent at the moment of a return with no network doesn't park before the check ends`() = runTest {
        val gate = LeaseGate(store, reader, refusalReload = { false }, clock = { currentTime })
        lifecycle()
        report()
        goBackground()
        reader.results += listOf(LeaseFileRead.Unreadable, LeaseFileRead.Unreadable)
        val statuses = mutableListOf<LeaseStatus>()
        backgroundScope.launch { store.status.collect { statuses += it } }
        runCurrent()

        // Stands in for CharacterRepositoryImpl.onAppReturned(), which runs at the same moment.
        var answer: LeaseCheck? = null
        backgroundScope.launch {
            assertTrue(returnCheck.await(30.seconds))
            answer = gate.check(CommandOrigin.App)
        }
        foreground.value = true
        runCurrent()
        advanceTimeBy(1_999)

        assertEquals(null, answer)
        assertFalse(statuses.any { it is LeaseStatus.Parked })

        advanceTimeBy(2)
        runCurrent()

        assertEquals(LeaseCheck.Allowed, answer)
        assertFalse(statuses.any { it is LeaseStatus.Parked })
        coVerify(exactly = 1) { client.onForeground() }
    }

    @Test
    fun `app commands are held from the background until the return check ends`() = runTest {
        lifecycle()
        report()
        foreground.value = true
        runCurrent()
        assertTrue(returnCheck.await(1.seconds))

        foreground.value = false
        runCurrent()
        assertFalse(returnCheck.await(1.seconds))

        reader.results += LeaseFileRead.Unreadable
        foreground.value = true
        runCurrent()
        assertFalse(returnCheck.await(500.milliseconds))

        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(returnCheck.await(1.seconds))
    }

    @Test
    fun `the first start doesn't call onForeground`() = runTest {
        lifecycle()
        foreground.value = true
        runCurrent()

        coVerify(exactly = 0) { client.onForeground() }
        coVerify { client.setAppState(true, any()) }
    }

    @Test
    fun `a release in flight is waited for before onForeground`() = runTest {
        val gate = CompletableDeferred<Boolean>()
        uploader.gate = gate
        lifecycle()
        report()
        goBackground()
        foreground.value = true
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()

        coVerify(exactly = 0) { client.onForeground() }

        gate.complete(true)
        runCurrent()

        coVerify(exactly = 1) { client.onForeground() }
        coVerifyOrder {
            client.onForeground()
            client.setAppState(true, any())
        }
    }

    @Test
    fun `the wait for a release in flight is bounded`() = runTest {
        uploader.gate = CompletableDeferred()
        lifecycle()
        report()
        goBackground()
        foreground.value = true
        runCurrent()

        advanceTimeBy(5_499)
        runCurrent()
        coVerify(exactly = 0) { client.onForeground() }
        advanceTimeBy(1)
        runCurrent()
        coVerify(exactly = 1) { client.onForeground() }
        assertTrue("a late release must not free the lease under the page", uploader.isCancelled)
    }

    @Test
    fun `no further try to release starts after the app is back`() = runTest {
        uploader.results = ArrayDeque(listOf(false, false, false))
        lifecycle()
        report()
        goBackground()
        assertEquals(1, uploader.calls.size)

        foreground.value = true
        runCurrent()
        advanceTimeBy(10_000)
        runCurrent()

        assertEquals(1, uploader.calls.size)
        coVerify(exactly = 1) { client.onForeground() }
    }

    @Test
    fun `each background releases again with the latest pair`() = runTest {
        lifecycle()
        report(epoch = 4)
        goBackground()
        foreground.value = true
        runCurrent()
        report(epoch = 5)
        foreground.value = false
        runCurrent()

        assertEquals(2, uploader.calls.size)
    }

    // -- Reply service (Android 14+)

    @Test
    fun `the service starts when a reply starts in the foreground`() = runTest {
        replyInForeground()

        assertEquals(1, replyService.starts)
    }

    @Test
    fun `the service doesn't start for a reply that starts in the background`() = runTest {
        lifecycle()
        report(busy = true)

        assertEquals(0, replyService.starts)
    }

    @Test
    fun `the service stops when the reply ends, with nothing released in the foreground`() = runTest {
        replyInForeground()
        report(busy = false)
        runCurrent()

        assertEquals(1, replyService.stops)
        assertTrue(uploader.calls.isEmpty())
    }

    @Test
    fun `a reply that ends in the background releases at busy false, without a save wait`() = runTest {
        // The page reports busy: false only once SillyTavern's save of the reply has completed
        // (or after its 3 s bound), so nothing else is waited for. Also the path when the app goes
        // to the background between the reply's end and that save.
        replyInForeground()
        toBackground()
        assertTrue(uploader.calls.isEmpty())

        report(busy = false)
        runCurrent()

        assertEquals(listOf("upload"), events)
        coVerify(exactly = 0) { client.interruptReply() }
        assertTrue(!store.replyInterrupted.value)
    }

    @Test
    fun `the service keeps running until the release after the reply is written`() = runTest {
        val gate = CompletableDeferred<Boolean>()
        uploader.gate = gate
        replyInForeground()
        toBackground()
        report(busy = false)
        runCurrent()
        assertEquals(listOf("upload"), events)
        assertEquals(0, replyService.stops)

        gate.complete(true)
        runCurrent()
        assertEquals(1, replyService.stops)
    }

    @Test
    fun `a new reply's service isn't stopped when the previous reply's release finishes`() = runTest {
        val gate = CompletableDeferred<Boolean>()
        uploader.gate = gate
        replyInForeground()
        toBackground()
        report(busy = false)
        runCurrent()
        toForeground()
        report(busy = true)
        runCurrent()
        assertEquals(2, replyService.starts)
        val stopsBefore = replyService.stops

        gate.complete(true)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(stopsBefore, replyService.stops)
        assertEquals(1, uploader.calls.size)
    }

    @Test
    fun `a new reply after a return during the interrupt gets its own interrupt`() = runTest {
        replyService.supported = false
        replyInForeground()
        toBackground()
        toForeground()
        report(busy = false)
        report(busy = true)
        runCurrent()
        toBackground()

        coVerify(exactly = 2) { client.interruptReply() }
    }

    @Test
    fun `time limit in the background waits for the release after the reply`() = runTest {
        val gate = CompletableDeferred<Boolean>()
        uploader.gate = gate
        val lifecycle = replyInForeground()
        toBackground()
        report(busy = false)
        runCurrent()
        lifecycle.onReplyServiceTimeout { events += "serviceStopped" }
        runCurrent()
        assertEquals(listOf("upload"), events)

        gate.complete(true)
        runCurrent()
        assertEquals(listOf("upload", "serviceStopped"), events)
    }

    @Test
    fun `the service keeps running until the interrupt's release is written`() = runTest {
        val gate = CompletableDeferred<Boolean>()
        uploader.gate = gate
        replyInForeground()
        toBackground()
        advanceTimeBy(45_000)
        runCurrent()
        replyEndsAndSaves()
        assertEquals(listOf("stop", "saved", "upload"), events)
        assertEquals(0, replyService.stops)

        gate.complete(true)
        runCurrent()
        assertEquals(1, replyService.stops)
    }

    @Test
    fun `a reply that ends after the return releases nothing`() = runTest {
        replyInForeground()
        toBackground()
        toForeground()
        report(busy = false)
        runCurrent()

        assertEquals(1, replyService.stops)
        assertTrue(uploader.calls.isEmpty())
    }

    @Test
    fun `a page that parks during the reply stops the service and releases nothing`() = runTest {
        replyInForeground()
        toBackground()
        report(state = "parked", reason = "lost", busy = false)
        runCurrent()

        assertEquals(1, replyService.stops)
        assertTrue(uploader.calls.isEmpty())
    }

    @Test
    fun `a file that didn't load during a reply keeps the service until the reply ends`() = runTest {
        // The page stays holder in the lease file and its chat save passes, so the reply goes on.
        replyInForeground()
        fileNotLoaded(busy = true)
        runCurrent()
        assertEquals(0, replyService.stops)

        fileNotLoaded(busy = false)
        runCurrent()

        assertEquals(1, replyService.stops)
        assertTrue(uploader.calls.isEmpty())
    }

    @Test
    fun `in the background a reply behind a file that didn't load finishes under the service`() = runTest {
        replyInForeground()
        fileNotLoaded(busy = true)
        runCurrent()
        toBackground()
        coVerify(exactly = 0) { client.interruptReply() }

        fileNotLoaded(busy = false)
        runCurrent()

        // Its release finds the page isn't holder, so nothing is uploaded and the service stops.
        coVerify(exactly = 0) { client.interruptReply() }
        assertEquals(1, replyService.stops)
        assertTrue(uploader.calls.isEmpty())
    }

    @Test
    fun `a reply behind a file that didn't load is interrupted at the background deadline`() = runTest {
        replyInForeground()
        fileNotLoaded(busy = true)
        runCurrent()
        toBackground()

        advanceTimeBy(45_001)
        runCurrent()

        coVerify(exactly = 1) { client.interruptReply() }
    }

    @Test
    fun `without the service, a reply behind a file that didn't load is interrupted in the background`() = runTest {
        replyService.supported = false
        replyInForeground()
        fileNotLoaded(busy = true)
        runCurrent()
        toBackground()

        coVerify(exactly = 1) { client.interruptReply() }
    }

    @Test
    fun `a service that couldn't start means the reply is interrupted in the background`() = runTest {
        replyService.startResult = false
        replyInForeground()
        toBackground()

        coVerify(exactly = 1) { client.interruptReply() }
    }

    // -- Time limit

    @Test
    fun `time limit in the foreground only stops the service`() = runTest {
        val lifecycle = replyInForeground()
        lifecycle.onReplyServiceTimeout { events += "serviceStopped" }
        runCurrent()

        assertEquals(listOf("serviceStopped"), events)
        coVerify(exactly = 0) { client.interruptReply() }
        assertTrue(uploader.calls.isEmpty())
    }

    @Test
    fun `after a time limit in the foreground, going to the background interrupts`() = runTest {
        val lifecycle = replyInForeground()
        lifecycle.onReplyServiceTimeout {}
        toBackground()

        coVerify(exactly = 1) { client.interruptReply() }
    }

    @Test
    fun `time limit in the background interrupts, releases, then stops the service`() = runTest {
        val lifecycle = replyInForeground()
        toBackground()
        lifecycle.onReplyServiceTimeout { events += "serviceStopped" }
        runCurrent()
        assertEquals(listOf("stop"), events)

        advanceTimeBy(500)
        replyEndsAndSaves()

        assertEquals(listOf("stop", "saved", "upload", "serviceStopped"), events)
        assertTrue(store.replyInterrupted.value)
    }

    @Test
    fun `time limit in the background stops the service within the allowed time`() = runTest {
        uploader.gate = CompletableDeferred()
        val lifecycle = replyInForeground()
        toBackground()
        lifecycle.onReplyServiceTimeout { events += "serviceStopped" }
        runCurrent()

        advanceTimeBy(8_499)
        runCurrent()
        assertEquals(listOf("stop", "upload"), events)  // no save report: released at the 3 s bound
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("stop", "upload", "serviceStopped"), events)
    }

    @Test
    fun `time limit after the reply's release was written just stops the service`() = runTest {
        val lifecycle = replyInForeground()
        toBackground()
        report(busy = false)
        runCurrent()
        events.clear()
        lifecycle.onReplyServiceTimeout { events += "serviceStopped" }
        runCurrent()

        assertEquals(listOf("serviceStopped"), events)
    }

    // -- Interrupt (Android 12–13: no service)

    @Test
    fun `without the service, a reply is interrupted on going to the background`() = runTest {
        replyService.supported = false
        replyInForeground()
        assertEquals(0, replyService.starts)
        toBackground()

        coVerify(exactly = 1) { client.interruptReply() }
        assertTrue(store.replyInterrupted.value)
    }

    @Test
    fun `without the service, the interrupt releases once the save is reported`() = runTest {
        replyService.supported = false
        replyInForeground()
        toBackground()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(listOf("stop"), events)

        replyEndsAndSaves()

        assertEquals(listOf("stop", "saved", "upload"), events)
    }

    @Test
    fun `busy false alone doesn't release before the bound`() = runTest {
        replyService.supported = false
        replyInForeground()
        toBackground()
        report(busy = false)
        advanceTimeBy(2_999)
        runCurrent()
        assertEquals(listOf("stop"), events)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("stop", "upload"), events)
    }

    @Test
    fun `a save report before busy false still waits for busy false`() = runTest {
        replyService.supported = false
        replyInForeground()
        toBackground()
        store.onChatSaved()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(listOf("stop"), events)

        report(busy = false)
        runCurrent()
        assertEquals(listOf("stop", "upload"), events)
    }

    @Test
    fun `a save reported before the interrupt doesn't count`() = runTest {
        replyService.supported = false
        replyInForeground()
        store.onChatSaved()
        toBackground()
        report(busy = false)
        advanceTimeBy(2_999)
        runCurrent()

        assertEquals(listOf("stop"), events)
    }

    @Test
    fun `the release still goes out when the wait runs out`() = runTest {
        replyService.supported = false
        replyInForeground()
        toBackground()

        advanceTimeBy(2_999)
        runCurrent()
        assertEquals(listOf("stop"), events)
        advanceTimeBy(1)
        runCurrent()

        assertEquals(listOf("stop", "upload"), events)
    }

    @Test
    fun `a return during the interrupt's wait releases nothing`() = runTest {
        replyService.supported = false
        replyInForeground()
        toBackground()
        toForeground()
        replyEndsAndSaves()

        assertEquals(listOf("stop", "saved"), events)
    }

    @Test
    fun `a page that parks during the interrupt's wait releases nothing`() = runTest {
        replyService.supported = false
        replyInForeground()
        toBackground()
        report(state = "parked", reason = "lost", busy = false)
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(listOf("stop"), events)
    }

    // -- Deadline in the background

    @Test
    fun `the deadline interrupts a reply still running in the background`() = runTest {
        replyInForeground()
        toBackground()

        advanceTimeBy(44_999)
        runCurrent()
        assertTrue(events.isEmpty())
        advanceTimeBy(1)
        runCurrent()

        assertEquals(listOf("stop"), events)
        assertTrue(store.replyInterrupted.value)
    }

    @Test
    fun `the deadline's interrupt keeps the order, then the reply's end stops the service`() = runTest {
        replyInForeground()
        toBackground()
        advanceTimeBy(45_000)
        runCurrent()
        advanceTimeBy(500)
        replyEndsAndSaves()

        assertEquals(listOf("stop", "saved", "upload"), events)
        assertEquals(1, replyService.stops)
    }

    @Test
    fun `the deadline's interrupt releases at once when the save is reported`() = runTest {
        replyInForeground()
        toBackground()
        advanceTimeBy(45_000)
        runCurrent()
        report(busy = false)
        advanceTimeBy(700)
        runCurrent()
        assertEquals(listOf("stop"), events)

        events += "saved"
        store.onChatSaved()
        runCurrent()
        assertEquals(listOf("stop", "saved", "upload"), events)
    }

    @Test
    fun `the deadline's interrupt still releases when the wait runs out`() = runTest {
        replyInForeground()
        toBackground()
        advanceTimeBy(45_000 + 2_999)
        runCurrent()
        assertEquals(listOf("stop"), events)
        advanceTimeBy(1)
        runCurrent()

        assertEquals(listOf("stop", "upload"), events)
    }

    @Test
    fun `a reply that ends before the deadline cancels it and releases once`() = runTest {
        replyInForeground()
        toBackground()
        advanceTimeBy(20_000)
        report(busy = false)
        runCurrent()
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(listOf("upload"), events)
        assertEquals(1, replyService.stops)
        coVerify(exactly = 0) { client.interruptReply() }
    }

    @Test
    fun `a return before the deadline cancels it`() = runTest {
        replyInForeground()
        toBackground()
        advanceTimeBy(20_000)
        toForeground()
        advanceTimeBy(60_000)
        runCurrent()

        assertTrue(events.isEmpty())
        coVerify(exactly = 0) { client.interruptReply() }
        assertEquals(0, replyService.stops)
    }

    @Test
    fun `a return while the deadline's release uploads waits for it before onForeground`() = runTest {
        val gate = CompletableDeferred<Boolean>()
        uploader.gate = gate
        replyInForeground()
        toBackground()
        advanceTimeBy(45_000)
        runCurrent()
        replyEndsAndSaves()
        assertEquals(listOf("stop", "saved", "upload"), events)

        toForeground()
        advanceTimeBy(1_000)
        runCurrent()
        coVerify(exactly = 0) { client.onForeground() }

        gate.complete(true)
        runCurrent()
        coVerifyOrder {
            client.onForeground()
            client.setAppState(true, any())
        }
    }

    @Test
    fun `the time limit cancels the deadline`() = runTest {
        val lifecycle = replyInForeground()
        toBackground()
        lifecycle.onReplyServiceTimeout { events += "serviceStopped" }
        runCurrent()
        replyEndsAndSaves()
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(listOf("stop", "saved", "upload", "serviceStopped"), events)
        coVerify(exactly = 1) { client.interruptReply() }
    }

    // -- A request to a service (a voice, a text, a picture)

    /** Started, holder, in the foreground; then the page asks a service. */
    private fun TestScope.requestInForeground(): LeaseLifecycle {
        val lifecycle = lifecycle()
        foreground.value = true
        runCurrent()
        report()
        store.onServiceRequest(true)
        runCurrent()
        return lifecycle
    }

    private fun TestScope.requestEnds() {
        store.onServiceRequest(false)
        runCurrent()
    }

    @Test
    fun `the service runs from a request's start to its end`() = runTest {
        requestInForeground()
        assertEquals(listOf(ReplyServiceWork.ServiceRequest), replyService.works)
        assertEquals(0, replyService.stops)

        requestEnds()
        assertEquals(1, replyService.stops)
    }

    @Test
    fun `leaving during a request releases at once and keeps the service until the answer`() = runTest {
        requestInForeground()
        toBackground()
        assertEquals(1, uploader.calls.size)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(0, replyService.stops)
        coVerify(exactly = 0) { client.interruptReply() }

        requestEnds()
        assertEquals(1, replyService.stops)
        assertEquals(1, uploader.calls.size)
    }

    @Test
    fun `a request that ends during the release keeps the service until it is written`() = runTest {
        uploader.gate = CompletableDeferred()
        requestInForeground()
        toBackground()
        requestEnds()
        assertEquals(0, replyService.stops)

        uploader.gate?.complete(true)
        runCurrent()
        assertEquals(1, replyService.stops)
    }

    @Test
    fun `a page load ends a request`() = runTest {
        requestInForeground()
        store.onPageStarted()
        runCurrent()

        assertEquals(1, replyService.stops)
    }

    @Test
    fun `a request that starts in the background starts no service`() = runTest {
        lifecycle()
        report()
        goBackground()
        store.onServiceRequest(true)
        runCurrent()

        assertEquals(0, replyService.starts)
    }

    @Test
    fun `without the service a request changes nothing about leaving`() = runTest {
        replyService.supported = false
        requestInForeground()
        toBackground()
        requestEnds()

        assertEquals(0, replyService.starts)
        assertEquals(1, uploader.calls.size)
    }

    @Test
    fun `the service stays on until both a reply and a request are over, each with a time limit of its own`() = runTest {
        replyInForeground()
        store.onServiceRequest(true)
        runCurrent()
        report(busy = false)
        runCurrent()
        assertEquals(ReplyServiceWork.ServiceRequest, replyService.works.last())
        assertEquals(0, replyService.stops)
        requestEnds()
        assertEquals(1, replyService.stops)

        store.onServiceRequest(true)
        runCurrent()
        report(busy = true)
        runCurrent()
        assertEquals(ReplyServiceWork.Reply, replyService.works.last())
        requestEnds()
        assertEquals(1, replyService.stops)
        report(busy = false)
        runCurrent()
        assertEquals(2, replyService.stops)
    }

    @Test
    fun `in the background the reply's end neither starts nor stops a service that a request needs`() = runTest {
        replyInForeground()
        store.onServiceRequest(true)
        runCurrent()
        toBackground()
        val starts = replyService.starts
        report(busy = false)
        runCurrent()

        assertEquals(starts, replyService.starts)
        assertEquals(0, replyService.stops)
        assertEquals(1, uploader.calls.size)
    }

    @Test
    fun `a long request renews the service in the foreground, and not in the background`() = runTest {
        requestInForeground()
        advanceTimeBy(5.minutes)
        runCurrent()
        assertEquals(3, replyService.starts)

        toBackground()
        advanceTimeBy(5.minutes)
        runCurrent()
        assertEquals(3, replyService.starts)
        toForeground()
        assertEquals(4, replyService.starts)
        advanceTimeBy(119.seconds)
        runCurrent()
        assertEquals(4, replyService.starts)
        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(5, replyService.starts)

        requestEnds()
        advanceTimeBy(5.minutes)
        runCurrent()
        assertEquals(5, replyService.starts)
        assertEquals(1, replyService.stops)
    }

    @Test
    fun `a return starts the service again for a request that outlasted it, and a late stop leaves that alone`() = runTest {
        uploader.gate = CompletableDeferred()
        val lifecycle = requestInForeground()
        toBackground()
        lifecycle.onReplyServiceTimeout { events += "serviceStopped" }
        runCurrent()
        toForeground()
        assertEquals(2, replyService.starts)

        uploader.gate?.complete(true)
        advanceTimeBy(10.seconds)
        runCurrent()
        assertEquals(0, replyService.stops)
        assertFalse("serviceStopped" in events)
        requestEnds()
        assertEquals(1, replyService.stops)
    }

    @Test
    fun `a renewal during a reply keeps the reply's notification`() = runTest {
        replyInForeground()
        store.onServiceRequest(true)
        advanceTimeBy(5.minutes)
        runCurrent()

        assertEquals(setOf(ReplyServiceWork.Reply), replyService.works.toSet())
    }

    @Test
    fun `a reply beside a request is still interrupted at the deadline`() = runTest {
        replyInForeground()
        store.onServiceRequest(true)
        toBackground()
        advanceTimeBy(45_001)
        runCurrent()
        replyEndsAndSaves()

        assertEquals(listOf("stop", "saved", "upload"), events)
        assertEquals(0, replyService.stops)
        requestEnds()
        assertEquals(1, replyService.stops)
    }

    @Test
    fun `the time limit stops the service while a request still runs, once`() = runTest {
        val lifecycle = requestInForeground()
        toBackground()
        lifecycle.onReplyServiceTimeout { events += "serviceStopped" }
        runCurrent()
        assertEquals(listOf("upload", "serviceStopped"), events)
        assertEquals(1, replyService.stops)

        requestEnds()
        assertEquals(1, replyService.stops)
        coVerify(exactly = 0) { client.interruptReply() }
    }

    private inner class FakeReplyService : ReplyServiceController {
        override var supported = true
        var startResult = true
        var starts = 0
        var stops = 0
        val works = mutableListOf<ReplyServiceWork>()

        override fun start(work: ReplyServiceWork): Boolean {
            starts++
            works += work
            return startResult
        }

        override fun stop() {
            stops++
        }
    }
}
