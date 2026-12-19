package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreviewAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryScene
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
    fun `a preview is pending until it closes, mapped with the scene`() = runTest {
        val repository = repository()
        assertNull(repository.preview.value)

        preview(1, title = "The keeper")
        val shown = repository.preview.value!!
        assertEquals("The keeper", shown.title)
        assertEquals(listOf("a", "b"), shown.keywords)
        assertEquals(MemoryScene(firstMessage = 1, lastMessage = 9, messageCount = 9, profile = "Main"), shown.scene)
        assertEquals(MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara"), shown.chat)

        bridge.onRawMessage("""{"v":1,"type":"memoryPreviewClosed","id":1}""")
        assertNull(repository.preview.value)
    }

    @Test
    fun `a new preview replaces the old, and a close of the old one leaves the new`() = runTest {
        val repository = repository()
        preview(1)
        val first = repository.preview.value!!.id
        preview(2)
        bridge.onRawMessage("""{"v":1,"type":"memoryPreviewClosed","id":1}""")

        val second = repository.preview.value!!
        assertEquals("T2", second.title)
        assertNotEquals(first, second.id)
    }

    @Test
    fun `a page load clears it, and the next page's preview 1 gets a new id`() = runTest {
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
    fun `discard presses Cancel`() = runTest {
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

    @Test
    fun `gone from the page, an old id, a refusal and an error`() = runTest {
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
}
