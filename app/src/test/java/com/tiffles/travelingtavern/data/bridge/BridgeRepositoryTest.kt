package com.tiffles.travelingtavern.data.bridge

import android.util.Log
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The lists the page reported are dropped on the sign-in page and kept on other errors and reloads; the setup flag lasts until ready. */
class BridgeRepositoryTest {

    private val repository = BridgeRepository(LeaseStateStore())

    @Before
    fun reportLists() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        listOf(
            """{"v":1,"type":"characters","items":[{"id":"Bob.png","name":"Bob","avatarUrl":"http://192.0.2.1:8000/thumbnail?type=avatar&file=Bob.png"}]}""",
            """{"v":1,"type":"recentChats","items":[{"characterId":"Bob.png","chatFile":"Bob - 1"}]}""",
            """{"v":1,"type":"lorebooks","items":[{"name":"Eldoria"}]}""",
            """{"v":1,"type":"personas","items":[{"avatarId":"user-default.png"}]}""",
            """{"v":1,"type":"apiConnection","api":"openai","connected":true}""",
            """{"v":1,"type":"presets","isChatCompletion":true,"apiName":"Chat Completion","names":["Calm"],"selected":"Calm"}""",
            """{"v":1,"type":"voiceSettings","service":"phone"}""",
            """{"v":1,"type":"pictureSettings"}"""
        ).forEach(repository::onRawMessage)
        assertListsKept()
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `the page's server is known from ready until the next page starts`() {
        val repository = BridgeRepository(LeaseStateStore())
        repository.onRawMessage("""{"v":1,"type":"generationState","running":false}""", "http://192.0.2.1:8000")
        assertNull(repository.server.value)
        repository.onRawMessage("""{"v":1,"type":"ready"}""", "http://192.0.2.1:8000")
        assertEquals("http://192.0.2.1:8000", repository.server.value)
        repository.onPageStarted()
        assertNull(repository.server.value)
    }

    @Test
    fun `the sign-in page drops every list`() {
        repository.onPageState(PageState.Error(PageError.SignInRequired))

        assertNull(repository.characters.value)
        assertNull(repository.chatActivity.value)
        assertNull(repository.lorebooks.value)
        assertNull(repository.personas.value)
        assertNull(repository.apiConnection.value)
        assertNull(repository.presets.value)
        assertNull(repository.voiceSettings.value)
        assertNull(repository.pictureSettings.value)
    }

    @Test
    fun `other page errors keep the lists`() {
        repository.onPageState(PageState.Error(PageError.Unreachable))
        repository.onPageState(PageState.Error(PageError.NotStarted))

        assertListsKept()
    }

    @Test
    fun `a reload keeps the lists`() {
        repository.onPageStarted()
        repository.onPageState(PageState.Loading)
        repository.onPageState(PageState.Ready)

        assertListsKept()
    }

    @Test
    fun `a reload clears everything that only the old page knew`() {
        fun states() = with(repository) {
            listOf(
                isReady, generating, isEditing, pictureState, openChat, mindRead, memoryPreview, memoryQuestion, memoryJobs,
                popupWaiting, memoryBooksOn, memoryBooksReported
            ).map { it.value }
        }
        val atStart = states()
        listOf(
            """{"v":1,"type":"ready"}""",
            """{"v":1,"type":"generationState","running":true}""",
            """{"v":1,"type":"editState","editing":true}""",
            """{"v":1,"type":"pictureState","isMaking":true}""",
            """{"v":1,"type":"chatChanged","characterId":"Bob.png","chatFile":"Bob - 1"}""",
            """{"v":1,"type":"mindRead","characterId":"Bob.png","chatFile":"Bob - 1","on":true}""",
            """{"v":1,"type":"memoryPreview","id":1,"title":"At sea","content":"C","chat":{"characterId":"Bob.png","chatFile":"Bob - 1"}}""",
            """{"v":1,"type":"memoryQuestion","id":3,"kind":"rollBackMemories","chat":{"characterId":"Bob.png","chatFile":"Bob - 1","name":"Bob"}}""",
            """{"v":1,"type":"memoryJobs","chat":{"characterId":"Bob.png","chatFile":"Bob - 1","name":"Bob"},"jobs":[]}""",
            """{"v":1,"type":"popupWaiting","waiting":true}""",
            """{"v":1,"type":"memoryBooksState","on":true}"""
        ).forEach(repository::onRawMessage)
        states().zip(atStart).forEachIndexed { index, (now, before) -> assertNotEquals("state $index", before, now) }

        repository.onPageStarted()

        assertEquals(atStart, states())
    }

    @Test
    fun `setupNeeded holds until ready, and a reload clears it`() {
        repository.onRawMessage("""{"v":1,"type":"setupNeeded"}""")
        assertTrue(repository.setupNeeded.value)

        repository.onRawMessage("""{"v":1,"type":"ready"}""")
        assertFalse(repository.setupNeeded.value)
        assertTrue(repository.isReady.value)

        repository.onPageStarted()
        repository.onRawMessage("""{"v":1,"type":"setupNeeded"}""")
        assertTrue(repository.setupNeeded.value)
        repository.onPageStarted()
        assertFalse(repository.setupNeeded.value)
    }

    @Test
    fun `what the page is stuck at follows the page and a reload clears it`() {
        assertNull(repository.stuckPage.value)

        repository.onRawMessage("""{"v":1,"type":"pageStuck","cause":"reply"}""")
        assertEquals(StuckPage.ReplySave, repository.stuckPage.value)
        repository.onRawMessage("""{"v":1,"type":"pageStuck","cause":null}""")
        assertNull(repository.stuckPage.value)

        repository.onRawMessage("""{"v":1,"type":"pageStuck","cause":"reply"}""")
        repository.onRawMessage("""{"v":1,"type":"pageStuck","cause":"chat"}""")
        assertEquals(StuckPage.ChatNotLoaded, repository.stuckPage.value)
        repository.onPageStarted()
        assertNull(repository.stuckPage.value)
    }

    @Test
    fun `a late setupNeeded after ready is ignored`() {
        repository.onRawMessage("""{"v":1,"type":"ready"}""")
        repository.onRawMessage("""{"v":1,"type":"setupNeeded"}""")

        assertFalse(repository.setupNeeded.value)
    }

    private fun assertListsKept() {
        assertNotNull(repository.characters.value)
        assertNotNull(repository.chatActivity.value)
        assertNotNull(repository.lorebooks.value)
        assertNotNull(repository.personas.value)
        assertNotNull(repository.apiConnection.value)
        assertNotNull(repository.presets.value)
        assertNotNull(repository.voiceSettings.value)
        assertNotNull(repository.pictureSettings.value)
    }

    @Test
    fun `a Primary id counts only when it is also a tie`() {
        repository.onRawMessage(
            """{"v":1,"type":"lorebooks","items":[{"name":"Eldoria","characterIds":["Mara.png","Elias.png"],"primaryCharacterIds":["Mara.png","stray.png"]}]}"""
        )

        val book = repository.lorebooks.value!!.single()

        assertEquals(listOf("Mara.png", "Elias.png"), book.characterIds)
        assertEquals(listOf("Mara.png"), book.primaryCharacterIds)
    }

    @Test
    fun `whether the newest message is at rest follows the page, and a new page starts at rest`() {
        assertTrue(repository.isChatAtRest.value)
        repository.onRawMessage("""{"v":1,"type":"visualNovelRest","rest":false}""")
        assertFalse(repository.isChatAtRest.value)
        repository.onPageStarted()
        assertTrue(repository.isChatAtRest.value)
    }
}
