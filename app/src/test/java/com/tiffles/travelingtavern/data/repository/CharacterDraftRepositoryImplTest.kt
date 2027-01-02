package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPrompt
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftResult
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class CharacterDraftRepositoryImplTest {

    private val lease = LeaseStateStore()
    private val bridge = BridgeRepository(lease)
    private val client: BridgeClient = mockk(relaxed = true)
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val repository = CharacterDraftRepositoryImpl(bridge, client, lease, scope.backgroundScope)
    private val prompt = DraftPrompt("system", "user")
    private val logged = mutableListOf<String>()

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } answers { logged += secondArg<String>(); 0 }
        every { Log.i(any(), any()) } answers { logged += secondArg<String>(); 0 }
        every { Log.w(any<String>(), any<String>()) } answers { logged += secondArg<String>(); 0 }
        coEvery { client.draftCharacter(any(), any(), any(), any()) } returns true
        ready()
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun ready() = bridge.onRawMessage("""{"v":1,"type":"ready"}""")

    /** The page answers request [id] (counted from 1). */
    private fun answer(body: String, id: Int = 1) = bridge.onRawMessage("""{"v":1,"type":"characterDraft","requestId":"cd$id",$body}""")

    private fun TestScope.drafting() = async { repository.draft(prompt) }

    private fun failed(cause: DraftFailureCause, words: String? = null) = DraftResult.Failed(DraftFailure(cause, words))

    private fun stops(times: Int) = coVerify(exactly = times) { client.stopDraft(any()) }

    @Test
    fun `the answer to its own request is the draft`() = scope.runTest {
        val draft = drafting()
        answer(""""ok":true,"text":"other","finish":"other","length":3000""", id = 9)
        assertFalse(draft.isCompleted)
        answer(""""ok":true,"text":"## Name\nWren","finish":"length","length":3000""")
        assertEquals(DraftResult.Written("## Name\nWren", cutOff = true), draft.await())
        coVerify(exactly = 1) { client.draftCharacter("cd1", "system", "user", 3000) }
        stops(0)
    }

    @Test
    fun `an answer that fills its length counts as cut off when nobody says how it ended`() = scope.runTest {
        listOf(2850 to true, 2849 to false).forEachIndexed { index, (tokens, cutOff) ->
            val draft = drafting()
            answer(""""ok":true,"text":"T","tokens":$tokens,"length":3000""", id = index + 1)
            assertEquals(DraftResult.Written("T", cutOff), draft.await())
        }
    }

    @Test
    fun `an empty answer and every error have their own cause`() = scope.runTest {
        val causes = listOf(
            """"ok":true,"text":" ","finish":"other","length":3000""" to failed(DraftFailureCause.Empty),
            """"ok":true,"text":"","finish":"length","length":3000""" to failed(DraftFailureCause.NoRoomLeft),
            """"ok":true,"text":"","thinking":true,"length":3000""" to failed(DraftFailureCause.NoRoomLeft),
            """"ok":false,"error":"noModel"""" to failed(DraftFailureCause.NotConnected),
            """"ok":false,"error":"busy"""" to failed(DraftFailureCause.ReplyRunning),
            """"ok":false,"error":"memoryBusy"""" to failed(DraftFailureCause.MemoryBooksWorking),
            """"ok":false,"error":"noAnswer"""" to failed(DraftFailureCause.ConnectionLost),
            """"ok":false,"error":"reloaded"""" to failed(DraftFailureCause.PageReloaded),
            """"ok":false,"error":"failed","status":429""" to failed(DraftFailureCause.TooManyRequests),
            """"ok":false,"error":"failed","words":"No oven"""" to failed(DraftFailureCause.Unknown, "No oven"),
            """"ok":false,"error":"stopped"""" to failed(DraftFailureCause.StoppedElsewhere)
        )
        causes.forEachIndexed { index, (body, expected) ->
            val draft = drafting()
            answer(body, id = index + 1)
            assertEquals(body, expected, draft.await())
        }
        stops(0)
    }

    @Test
    fun `a page that reloads ends the draft`() = scope.runTest {
        val draft = drafting()
        bridge.onPageStarted()
        assertEquals(failed(DraftFailureCause.PageReloaded), draft.await())
        coVerify(exactly = 1) { client.draftCharacter(any(), any(), any(), any()) }
    }

    @Test
    fun `a takeover ends the draft, a lease that can't be read for a moment doesn't`() = scope.runTest {
        val draft = drafting()
        lease.onPreCheckFailed(ParkReason.Unreadable)
        assertFalse(draft.isCompleted)
        lease.onPreCheckFailed(ParkReason.Held)
        assertEquals(failed(DraftFailureCause.PageReloaded), draft.await())
    }

    @Test
    fun `a draft the app stopped in the background says so, without the notice about a cut-off reply`() = scope.runTest {
        // The page's answer can come before or after the app has noted its stop.
        val late = drafting()
        answer(""""ok":false,"error":"stopped"""")
        lease.onReplyInterrupted()
        assertEquals(failed(DraftFailureCause.InBackground), late.await())
        assertFalse(lease.replyInterrupted.value)

        val early = drafting()
        lease.onReplyInterrupted()
        answer(""""ok":false,"error":"stopped"""", id = 2)
        assertEquals(failed(DraftFailureCause.InBackground), early.await())
        assertFalse(lease.replyInterrupted.value)
    }

    @Test
    fun `a notice about a cut-off reply that was there before a draft stays`() = scope.runTest {
        lease.onReplyInterrupted()
        val draft = drafting()
        lease.onReplyInterrupted()
        answer(""""ok":false,"error":"stopped"""")
        draft.await()
        assertTrue(lease.replyInterrupted.value)
    }

    @Test
    fun `nobody waiting any more stops it in SillyTavern`() = scope.runTest {
        val draft = drafting()
        draft.cancelAndJoin()
        coVerify(exactly = 1) { client.stopDraft("cd1") }
    }

    @Test
    fun `a draft the lease refuses isn't sent`() = scope.runTest {
        coEvery { client.draftCharacter(any(), any(), any(), any()) } returns false
        assertEquals(DraftResult.NotSent, drafting().await())
    }

    @Test
    fun `a page still loading is waited for, but not forever`() = scope.runTest {
        bridge.onPageStarted()
        val draft = drafting()
        coVerify(exactly = 0) { client.draftCharacter(any(), any(), any(), any()) }
        ready()
        coVerify(exactly = 1) { client.draftCharacter("cd1", any(), any(), any()) }
        answer(""""ok":true,"text":"T","finish":"other","length":3000""")
        assertEquals(DraftResult.Written("T", cutOff = false), draft.await())

        bridge.onPageStarted()
        val never = drafting()
        advanceTimeBy(CharacterDraftRepositoryImpl.PAGE_LIMIT + 1.seconds)
        assertEquals(failed(DraftFailureCause.ConnectionLost), never.await())
        coVerify(exactly = 1) { client.draftCharacter(any(), any(), any(), any()) }
    }

    @Test
    fun `neither text nor words are logged`() = scope.runTest {
        val draft = drafting()
        answer(""""ok":true,"text":"secret text","finish":"other","length":3000""")
        draft.await()
        val second = drafting()
        answer(""""ok":false,"error":"failed","words":"secret words"""", id = 2)
        second.await()
        assertTrue(logged.isNotEmpty())
        assertFalse(logged.any { it.contains("secret") })
    }
}
