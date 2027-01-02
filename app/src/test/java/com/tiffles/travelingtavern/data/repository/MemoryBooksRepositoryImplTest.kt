package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreviewAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryCommand
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryScene
import com.tiffles.travelingtavern.domain.model.memorybooks.EditedSummary
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryCard
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreviewAnswer
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MemoryBooksRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val leaseStatus = MutableStateFlow<LeaseStatus>(LeaseStatus.Holder(busy = false, connected = true))
    private val lease: LeaseStateStore = mockk { every { status } returns leaseStatus }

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

    private fun TestScope.repository() =
        MemoryBooksRepositoryImpl(bridge, client, lease, backgroundScope + UnconfinedTestDispatcher(testScheduler))

    private fun preview(id: Int, title: String = "T$id") =
        bridge.onRawMessage(
            """{"v":1,"type":"memoryPreview","id":$id,"title":"$title","content":"C","keywords":["a","b"],""" +
                """"scene":{"start":1,"end":9,"count":9,"profile":"Main"},""" +
                """"chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"}}"""
        )

    private fun failureOf(result: Result<*>) = (result.exceptionOrNull() as MemoryBooksException).failure

    @Test
    fun `availability waits for Memory Books after a ready page, once, then says off`() = runTest {
        val repository = repository()
        assertEquals(MemoryBooksAvailability.Checking, repository.availability.value)
        advanceTimeBy(MemoryBooksRepositoryImpl.REPORT_WAIT - 1.seconds)
        assertEquals(MemoryBooksAvailability.Checking, repository.availability.value)
        advanceTimeBy(2.seconds)
        assertEquals(MemoryBooksAvailability.Off, repository.availability.value)
        bridge.onRawMessage("""{"v":1,"type":"memoryBooksState","on":true}""")
        assertEquals(MemoryBooksAvailability.On, repository.availability.value)
    }

    @Test
    fun `availability is checking while a reloaded page isn't ready, then follows what Memory Books says`() = runTest {
        val repository = repository()
        bridge.onRawMessage("""{"v":1,"type":"memoryBooksState","on":true}""")
        bridge.onPageStarted()
        advanceTimeBy(MemoryBooksRepositoryImpl.REPORT_WAIT * 3)
        assertEquals(MemoryBooksAvailability.Checking, repository.availability.value)
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        bridge.onRawMessage("""{"v":1,"type":"memoryBooksState","on":false}""")
        assertEquals(MemoryBooksAvailability.Off, repository.availability.value)
    }

    @Test
    fun `a preview is pending until it closes, mapped with the scene`() = runTest {
        val repository = repository()
        assertNull(repository.preview.value)

        preview(1, title = "The keeper")
        val shown = repository.preview.value as MemoryPreview
        assertEquals("The keeper", shown.title)
        assertEquals(listOf("a", "b"), shown.keywords)
        assertEquals(MemoryScene(firstMessage = 1, lastMessage = 9, messageCount = 9, profile = "Main"), shown.scene)
        assertEquals(MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara"), shown.chat)

        bridge.onRawMessage("""{"v":1,"type":"memoryPreviewClosed","id":1}""")
        assertNull(repository.preview.value)
    }

    @Test
    fun `a tracker's preview has the tracker's name, a memory's preview has none`() = runTest {
        val repository = repository()
        bridge.onRawMessage(
            """{"v":1,"type":"memoryPreview","id":1,"title":"Assess (STMB SidePrompt)","content":"C","titleLocked":true,""" +
                """"trackerName":"Assess","chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"}}"""
        )
        assertEquals("Assess", (repository.preview.value as MemoryPreview).trackerName)

        bridge.onRawMessage(
            """{"v":1,"type":"memoryPreview","id":2,"title":"T","content":"C","trackerName":"Assess",""" +
                """"chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"}}"""
        )
        assertNull((repository.preview.value as MemoryPreview).trackerName)
    }

    @Test
    fun `a new preview replaces the old, and a close of the old one leaves the new`() = runTest {
        val repository = repository()
        preview(1)
        val first = repository.preview.value!!.id
        preview(2)
        bridge.onRawMessage("""{"v":1,"type":"memoryPreviewClosed","id":1}""")

        val second = repository.preview.value as MemoryPreview
        assertEquals("T2", second.title)
        assertNotEquals(first, second.id)
    }

    @Test
    fun `a page load removes the preview, and the first one on the new page gets a new id`() = runTest {
        val repository = repository()
        preview(1)
        val before = repository.preview.value!!.id

        bridge.onPageStarted()
        assertNull(repository.preview.value)

        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        preview(1)
        assertTrue(repository.preview.value!!.id > before)
    }

    @Test
    fun `a parked page has no preview for the app`() = runTest {
        val repository = repository()
        preview(1)

        leaseStatus.value = LeaseStatus.Parked(ParkReason.Held)

        assertNull(repository.preview.value)
    }

    @Test
    fun `each preview is claimed once`() = runTest {
        val repository = repository()
        preview(1)
        val id = repository.preview.value!!.id

        assertTrue(repository.claimReview(id))
        assertFalse(repository.claimReview(id))
        preview(2)
        assertTrue(repository.claimReview(repository.preview.value!!.id))
    }

    @Test
    fun `a requested review is claimable once more`() = runTest {
        val repository = repository()
        preview(1)
        val id = repository.preview.value!!.id
        assertTrue(repository.claimReview(id))

        repository.requestReview(id)

        assertTrue(repository.claimReview(id))
        assertFalse(repository.claimReview(id))
    }

    @Test
    fun `save sends the page's id and the edited fields, and maps the answers`() = runTest {
        val repository = repository()
        preview(5)
        val id = repository.preview.value!!.id
        coEvery { client.answerMemoryPreview(any(), 5, "save", "New", "Text", listOf("x")) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"memoryPreviewResult","requestId":"${firstArg<String>()}","ok":true}""")
            true
        }

        assertTrue(repository.answer(id, MemoryPreviewAnswer.Save("New", "Text", listOf("x"))).isSuccess)
    }

    @Test
    fun `discarding a memory preview presses Memory Books' Cancel`() = runTest {
        val repository = repository()
        preview(2)
        val id = repository.preview.value!!.id
        coEvery { client.answerMemoryPreview(any(), any(), any(), any(), any(), any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"memoryPreviewResult","requestId":"${firstArg<String>()}","ok":true}""")
            true
        }

        repository.answer(id, MemoryPreviewAnswer.Discard)

        coVerify { client.answerMemoryPreview(any(), 2, "discard", any(), any(), any()) }
    }

    private fun summaries(id: Int, kind: String = """"tier":"Arc","level":1""") = bridge.onRawMessage(
        """{"v":1,"type":"summaryPreview","id":$id,$kind,"choices":true,"saved":1,"leftOver":2,""" +
            """"cards":[{"index":0,"title":"T","content":"C","keywords":["a"],"keep":true,""" +
            """"sources":[{"title":"[001] - One"}]}],""" +
            """"chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"}}"""
    )

    private fun answerSummariesWith(result: String) = coEvery { client.answerSummaryPreview(any(), any(), any(), any()) } coAnswers {
        bridge.onRawMessage("""{"v":1,"type":"memoryPreviewResult","requestId":"${firstArg<String>()}",$result}""")
        true
    }

    @Test
    fun `a summary preview stays until it closes, and its id counts on from the memory previews`() = runTest {
        val repository = repository()
        preview(1)
        val before = repository.preview.value!!.id
        summaries(2)

        assertEquals(
            SummaryPreview(
                id = before + 1, tier = "Arc", kind = SummaryKind.Arc, choices = true, saved = 1, leftOver = 2,
                cards = listOf(SummaryCard(0, "T", "C", listOf("a"), keep = true, sources = listOf("[001] - One"))),
                chat = MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara")
            ),
            repository.preview.value
        )
        bridge.onRawMessage("""{"v":1,"type":"memoryPreviewClosed","id":2}""")
        assertNull(repository.preview.value)
    }

    @Test
    fun `a summary preview's kind comes from its number, and stays unknown without one`() = runTest {
        val repository = repository()
        fun kindOf(json: String): SummaryKind? {
            summaries(3, json)
            return (repository.preview.value as SummaryPreview).kind
        }

        assertEquals(SummaryKind.Chapter, kindOf(""""tier":"Chapter","level":2"""))
        assertEquals(SummaryKind.Epic, kindOf(""""tier":"Epic","level":6"""))
        assertNull(kindOf(""""tier":"Kapitel""""))
        assertNull(kindOf(""""tier":"Tier 7","level":7"""))
    }

    @Test
    fun `each summary answer presses its button with the page's id`() = runTest {
        val repository = repository()
        summaries(7)
        val id = repository.preview.value!!.id
        val cards = listOf(EditedSummary(0, "New", "Text", listOf("x"), keep = false))
        answerSummariesWith(""""ok":true""")

        assertTrue(repository.answerSummaries(id, SummaryPreviewAnswer.Save(cards)).isSuccess)
        assertTrue(repository.answerSummaries(id, SummaryPreviewAnswer.TryAgain).isSuccess)
        assertTrue(repository.answerSummaries(id, SummaryPreviewAnswer.Discard).isSuccess)

        coVerify { client.answerSummaryPreview(any(), 7, "save", cards) }
        coVerify { client.answerSummaryPreview(any(), 7, "retry", emptyList()) }
        coVerify { client.answerSummaryPreview(any(), 7, "discard", emptyList()) }
    }

    @Test
    fun `changed cards and a wrong kind of preview are reported as failures of their own`() = runTest {
        val repository = repository()
        summaries(1)
        val id = repository.preview.value!!.id
        answerSummariesWith(""""ok":false,"error":"mismatch"""")

        assertEquals(MemoryBooksFailure.Changed, failureOf(repository.answerSummaries(id, SummaryPreviewAnswer.TryAgain)))
        answerSummariesWith(""""ok":false,"error":"loading"""")
        assertEquals(MemoryBooksFailure.ChatLoading, failureOf(repository.answerSummaries(id, SummaryPreviewAnswer.TryAgain)))
        assertEquals(MemoryBooksFailure.Gone, failureOf(repository.answer(id, MemoryPreviewAnswer.Discard)))
        preview(2)
        assertEquals(MemoryBooksFailure.Gone, failureOf(repository.answerSummaries(repository.preview.value!!.id, SummaryPreviewAnswer.Discard)))
    }

    @Test
    fun `an answer to a preview that is gone, refused or failed has its own failure`() = runTest {
        val repository = repository()
        preview(1)
        val id = repository.preview.value!!.id
        coEvery { client.answerMemoryPreview(any(), any(), "discard", any(), any(), any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"memoryPreviewResult","requestId":"${firstArg<String>()}","ok":false,"error":"gone"}""")
            true
        }
        coEvery { client.answerMemoryPreview(any(), any(), "save", any(), any(), any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"memoryPreviewResult","requestId":"${firstArg<String>()}","ok":false,"error":"failed"}""")
            true
        }

        assertEquals(MemoryBooksFailure.Gone, failureOf(repository.answer(id, MemoryPreviewAnswer.Discard)))
        assertEquals(MemoryBooksFailure.Failed, failureOf(repository.answer(id, MemoryPreviewAnswer.Save("T", "C", emptyList()))))
        coEvery { client.answerMemoryPreview(any(), any(), "save", any(), any(), any()) } returns false
        assertEquals(MemoryBooksFailure.Failed, failureOf(repository.answer(id, MemoryPreviewAnswer.Save("T", "C", emptyList()))))
        assertEquals(MemoryBooksFailure.Gone, failureOf(repository.answer(id + 1, MemoryPreviewAnswer.Discard)))
    }

    private fun jobs(vararg rows: String) = bridge.onRawMessage(
        """{"v":1,"type":"memoryJobs","chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"},""" +
            """"jobs":[${rows.joinToString(",")}]}"""
    )

    private fun ask(id: Int) = bridge.onRawMessage(
        """{"v":1,"type":"memoryQuestion","id":$id,"kind":"rollBackMemories","count":2,""" +
            """"chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"}}"""
    )

    private fun answersWith(fields: String) {
        coEvery { client.answerMemoryQuestion(any(), any(), any(), any()) } answers {
            bridge.onRawMessage("""{"v":1,"type":"memoryQuestionResult","requestId":"${firstArg<String>()}",$fields}""")
            true
        }
    }

    @Test
    fun `a question stays until it is closed, and is hidden while the page is parked or reloaded`() = runTest {
        val repository = repository()
        ask(1)
        val first = repository.question.value as MemoryQuestion.RollBackMemories
        assertEquals(2, first.count)

        leaseStatus.value = LeaseStatus.Parked(ParkReason.Unreadable)
        assertNull(repository.question.value)
        leaseStatus.value = LeaseStatus.Holder(busy = false, connected = true)
        bridge.onRawMessage("""{"v":1,"type":"memoryQuestionClosed","id":2}""")
        assertEquals(first, repository.question.value)
        bridge.onRawMessage("""{"v":1,"type":"memoryQuestionClosed","id":1}""")
        assertNull(repository.question.value)

        ask(2)
        bridge.onPageStarted()
        assertNull(repository.question.value)
        ask(1)
        assertNotEquals(first.id, repository.question.value?.id)
    }

    @Test
    fun `an answer is sent to the right question with its value, and each refusal is told apart`() = runTest {
        val repository = repository()
        ask(4)
        val id = checkNotNull(repository.question.value).id

        answersWith("\"ok\":true")
        assertTrue(repository.answerQuestion(id, MemoryAnswer.Lorebook("Harbor")).isSuccess)
        coVerify { client.answerMemoryQuestion(any(), 4, "lorebook", "Harbor") }
        assertTrue(repository.answerQuestion(id, MemoryAnswer.DeleteAffected).isSuccess)
        coVerify { client.answerMemoryQuestion(any(), 4, "affected", null) }

        for ((error, failure) in listOf(
            "gone" to MemoryBooksFailure.Gone, "busy" to MemoryBooksFailure.Busy,
            "loading" to MemoryBooksFailure.ChatLoading, "failed" to MemoryBooksFailure.Failed
        )) {
            answersWith("\"ok\":false,\"error\":\"$error\"")
            assertEquals(failure, failureOf(repository.answerQuestion(id, MemoryAnswer.DeleteAffected)))
        }
        assertEquals(MemoryBooksFailure.Gone, failureOf(repository.answerQuestion(id + 100, MemoryAnswer.Later)))
    }

    @Test
    fun `every answer gets as long as the page waits for Memory Books`() = runTest {
        val repository = repository()
        ask(4)
        val id = checkNotNull(repository.question.value).id
        coEvery { client.answerMemoryQuestion(any(), any(), any(), any()) } coAnswers {
            val requestId = firstArg<String>()
            backgroundScope.launch {
                delay(63.seconds)
                bridge.onRawMessage("""{"v":1,"type":"memoryQuestionResult","requestId":"$requestId","ok":true}""")
            }
            true
        }
        for (answer in listOf(MemoryAnswer.SaveSummary, MemoryAnswer.ForgetSummary, MemoryAnswer.MoveOn)) {
            assertTrue("$answer", repository.answerQuestion(id, answer).isSuccess)
        }
    }

    @Test
    fun `jobs keep their chat, and jobs in review or in an unknown state are left out`() = runTest {
        val repository = repository()
        assertTrue(repository.jobs.value.isEmpty())

        jobs(
            """{"id":"a","state":"making","kind":"memory","title":"Memory","start":14,"end":15,"elapsed":42}""",
            """{"id":"b","state":"waiting","kind":"other","title":"Arc","tier":1}""",
            """{"id":"c","state":"failed","kind":"memory","title":"Memory","error":"No answer"}""",
            """{"id":"d","state":"review","kind":"memory"}""",
            """{"id":"e","state":"someday","kind":"memory"}"""
        )

        val list = repository.jobs.value
        assertEquals(listOf("a", "b", "c"), list.map { it.id })
        assertEquals(listOf(MemoryJobState.Making, MemoryJobState.Waiting, MemoryJobState.Failed), list.map { it.state })
        assertEquals(MemoryJobKind.Other, list[1].kind)
        assertEquals(listOf(null, SummaryKind.Arc, null), list.map { it.summary })
        assertEquals(14, list[0].firstMessage)
        assertEquals(15, list[0].lastMessage)
        assertNotNull(list[0].started)
        assertNull(list[1].started)
        assertEquals("No answer", list[2].error)
        assertEquals(MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara"), list[0].chat)
    }

    @Test
    fun `a summary whose memories changed is marked`() = runTest {
        val repository = repository()
        jobs("""{"id":"a","state":"failed","kind":"other","title":"Arc","changed":true}""", """{"id":"b","state":"failed","kind":"other","title":"Arc"}""")
        assertEquals(listOf(true, false), repository.jobs.value.map { it.sourcesChanged })
    }

    @Test
    fun `a waiting pop-up is what the page last said, not while parked and not after a reload`() = runTest {
        val repository = repository()
        val waiting = """{"v":1,"type":"popupWaiting","waiting":true}"""
        bridge.onRawMessage(waiting)
        assertTrue(repository.popupWaiting.value)
        bridge.onPageStarted()
        assertEquals(false, repository.popupWaiting.value)
        bridge.onRawMessage(waiting)
        leaseStatus.value = LeaseStatus.Parked(ParkReason.Held)
        assertEquals(false, repository.popupWaiting.value)
    }

    @Test
    fun `jobs are cleared by a page load, and empty while parked`() = runTest {
        val repository = repository()
        jobs("""{"id":"a","state":"making"}""")
        leaseStatus.value = LeaseStatus.Parked(ParkReason.Held)
        assertTrue(repository.jobs.value.isEmpty())

        leaseStatus.value = LeaseStatus.Holder(busy = false, connected = true)
        assertEquals(1, repository.jobs.value.size)
        bridge.onPageStarted()
        assertTrue(repository.jobs.value.isEmpty())
    }

    @Test
    fun `a dismissed failure stays off the list, and a new one shows`() = runTest {
        val repository = repository()
        jobs("{\"id\":\"a\",\"state\":\"failed\"}", "{\"id\":\"b\",\"state\":\"making\"}")
        repository.dismissFailedJob("a")
        assertEquals(listOf("b"), repository.jobs.value.map { it.id })

        jobs("{\"id\":\"a\",\"state\":\"failed\"}", "{\"id\":\"b\",\"state\":\"failed\"}")
        assertEquals(listOf("b"), repository.jobs.value.map { it.id })
    }

    @Test
    fun `Cancel and Retry press the job's own button, and a missing job or a failure is told apart`() = runTest {
        val repository = repository()
        jobs("""{"id":"a","state":"making"}""", """{"id":"b","state":"failed"}""")
        coEvery { client.cancelMemoryJob(any(), "a") } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"memoryJobResult","requestId":"${firstArg<String>()}","ok":true}""")
            true
        }
        coEvery { client.retryMemoryJob(any(), "b") } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"memoryJobResult","requestId":"${firstArg<String>()}","ok":false,"error":"gone"}""")
            true
        }

        assertTrue(repository.cancelJob("a").isSuccess)
        assertEquals(MemoryBooksFailure.Gone, failureOf(repository.retryJob("b")))
        assertEquals(MemoryBooksFailure.Gone, failureOf(repository.cancelJob("zzz")))
        coVerify(exactly = 0) { client.cancelMemoryJob(any(), "zzz") }

        coEvery { client.cancelMemoryJob(any(), "a") } returns false
        assertEquals(MemoryBooksFailure.Failed, failureOf(repository.cancelJob("a")))
    }

    /** The page answers each makeMemory with [ok]. Returns the requests' ids. */
    private fun answerMakeMemory(ok: Boolean = true): List<String> = mutableListOf<String>().also { ids ->
        coEvery { client.makeMemory(any(), any(), any()) } coAnswers {
            ids += firstArg<String>()
            bridge.onRawMessage("""{"v":1,"type":"memoryJobResult","requestId":"${firstArg<String>()}","ok":$ok}""")
            true
        }
    }

    private fun commandOver(requestId: String) = bridge.onRawMessage("""{"v":1,"type":"memoryCommandOver","requestId":"$requestId"}""")

    @Test
    fun `Make a memory counts as running for its chat until the page says it is over`() = runTest {
        val repository = repository()
        bridge.onRawMessage("""{"v":1,"type":"chatChanged","characterId":"Mara.png","chatFile":"Mara - 1"}""")
        val chat = bridge.openChat.value!!.let { OpenChat(it.characterId, it.chatFile) }
        val ids = answerMakeMemory()

        assertTrue(repository.makeMemory(3, 5).isSuccess)
        assertEquals(MemoryCommand(chat, 3..5), repository.memoryCommand.value)
        assertTrue(repository.makeMemory(null, null).isSuccess)
        assertEquals(MemoryCommand(chat, null), repository.memoryCommand.value)
        commandOver(ids[0])
        assertEquals("the first one's end isn't the second one's", MemoryCommand(chat, null), repository.memoryCommand.value)
        commandOver(ids[1])
        assertNull(repository.memoryCommand.value)
    }

    @Test
    fun `Make a memory doesn't count as running when refused, parked or after a page load`() = runTest {
        val repository = repository()
        bridge.onRawMessage("""{"v":1,"type":"chatChanged","characterId":"Mara.png","chatFile":"Mara - 1"}""")
        answerMakeMemory(ok = false)
        assertTrue(repository.makeMemory(null, null).isFailure)
        assertNull(repository.memoryCommand.value)

        answerMakeMemory()
        repository.makeMemory(null, null)
        assertNotNull(repository.memoryCommand.value)
        leaseStatus.value = LeaseStatus.Parked(ParkReason.Held)
        assertNull(repository.memoryCommand.value)
        leaseStatus.value = LeaseStatus.Holder(busy = false, connected = true)
        assertNotNull(repository.memoryCommand.value)
        bridge.onPageStarted()
        assertNull(repository.memoryCommand.value)
    }

    @Test
    fun `a closed notice stays closed`() = runTest {
        val repository = repository()
        repository.dismissJobNotice("a")
        assertEquals(setOf("a"), repository.dismissedJobNotices.value)
    }

    @Test
    fun `the memory book is mapped, entries of unknown kinds left out, titles split`() = runTest {
        val repository = repository()
        coEvery { client.requestMemoryBook(any(), "Mara.png", "Mara - 1") } coAnswers {
            bridge.onRawMessage(
                """{"v":1,"type":"memoryBook","requestId":"${firstArg<String>()}","ok":true,"book":"Harbor","boundary":15,"messageCount":20,""" +
                    """"entries":[{"uid":3,"title":"004 - Sea","kind":"memory","start":14,"end":15,"chatId":"Mara - 1"},""" +
                    """{"uid":4,"title":"x","kind":"someday"},{"uid":5,"title":"[ARC 001] - Arc","kind":"summary","tier":1}]}"""
            )
            true
        }

        val book = repository.memoryBook("Mara.png", "Mara - 1").getOrThrow()

        assertEquals("Harbor", book.name)
        assertEquals(4, book.newMessages)
        assertEquals(listOf(3, 5), book.entries.map { it.uid })
        assertEquals(4, book.entries[0].title.number)
        assertEquals("Sea", book.entries[0].title.text)
        assertEquals(MemoryKind.Summary, book.entries[1].kind)
    }

    @Test
    fun `a wrong chat, a missing lorebook and no answer each fail on their own way`() = runTest {
        val repository = repository()
        coEvery { client.requestMemoryBook(any(), any(), any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"memoryBook","requestId":"${firstArg<String>()}","ok":false,"error":"notOpen"}""")
            true
        }
        coEvery { client.requestMemories(any(), "Gone") } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"memoryBook","requestId":"${firstArg<String>()}","ok":false,"error":"notFound"}""")
            true
        }
        coEvery { client.requestMemories(any(), "Refused") } returns false

        assertEquals(MemoryBooksFailure.NotOpen, failureOf(repository.memoryBook("Mara.png", "Mara - 1")))
        assertEquals(MemoryBooksFailure.Gone, failureOf(repository.memories("Gone")))
        assertEquals(MemoryBooksFailure.Failed, failureOf(repository.memories("Refused")))
    }

    @Test
    fun `Memory Books on is what the page last said, off after a reload`() = runTest {
        val repository = repository()
        bridge.onRawMessage("""{"v":1,"type":"memoryBooksState","on":true}""")
        assertTrue(repository.available.value)
        bridge.onPageStarted()
        assertFalse(repository.available.value)
    }

    @Test
    fun `the chat's three switches are read and saved, each as itself`() = runTest {
        var line = true
        var jump = false
        val reply: (String) -> Boolean = { id ->
            bridge.onRawMessage("""{"v":1,"type":"chatDisplay","requestId":"$id","ok":true,"line":$line,"jumpButton":$jump,"clipButton":false}""")
            true
        }
        coEvery { client.requestChatDisplay(any()) } answers { reply(firstArg()) }
        coEvery { client.setChatDisplay(any(), any(), any(), any()) } answers {
            line = secondArg()
            jump = thirdArg()
            reply(firstArg())
        }
        val repository = repository()

        assertEquals(MemoryBooksDisplay(line = true, jumpButton = false, clipButton = false), repository.display().getOrThrow())
        val changed = MemoryBooksDisplay(line = false, jumpButton = true, clipButton = false)
        assertEquals(changed, repository.setDisplay(changed).getOrThrow())
        coVerify { client.setChatDisplay(any(), line = false, jumpButton = true, clipButton = false) }

        coEvery { client.requestChatDisplay(any()) } answers {
            bridge.onRawMessage("""{"v":1,"type":"chatDisplay","requestId":"${firstArg<String>()}","ok":false}""")
            true
        }
        assertEquals(MemoryBooksFailure.Failed, failureOf(repository.display()))
    }

    @Test
    fun `a message tapped while choosing is passed on`() = runTest {
        val picked = mutableListOf<Int>()
        val repository = repository()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.pickedMessages.collect { picked += it } }

        bridge.onRawMessage("""{"v":1,"type":"messagePicked","id":12}""")

        assertEquals(listOf(12), picked)
    }
}
