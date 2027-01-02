package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.lifecycle.AppForegroundTracker
import com.tiffles.travelingtavern.data.media.LoadedPictures
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.session.ReturnCheck
import com.tiffles.travelingtavern.domain.FakeEmotionRepository
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionChange
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionFile
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionsResult
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExpressionRepositoryImplTest {

    private val scope = TestScope(UnconfinedTestDispatcher())
    private val lease = LeaseStateStore()
    private val bridge = BridgeRepository(lease)
    private val client: BridgeClient = mockk(relaxed = true)
    private val address = MutableStateFlow(ServerConfig("http://192.0.2.1:8000", username = null, hasPassword = false))
    private val servers = mockk<ServerConfigRepository> { every { observe() } returns address }
    private val forgotten = mutableListOf<String>()
    private val loaded = object : LoadedPictures {
        override suspend fun forget(url: String) {
            forgotten += url
        }
    }
    private val foreground = AppForegroundTracker().apply { onStart(mockk()) }
    private val returnCheck = ReturnCheck()
    private val emotions = FakeEmotionRepository()
    private val repository = ExpressionRepositoryImpl(bridge, client, lease, servers, loaded, foreground, returnCheck, emotions, scope.backgroundScope)
    private val logged = mutableListOf<String>()

    /** What SillyTavern's list says, one after another; the last one stays. */
    private val lists = ArrayDeque<String>()
    private var listsAsked = 0
    private var sent = 0
    private var onSend: (String) -> Unit = {}
    private val file = ExpressionFile("webp", byteArrayOf(1, 2, 3))

    private fun listAnswer(requestId: String): Boolean {
        listsAsked++
        val body = if (lists.size > 1) lists.removeFirst() else lists.first()
        page("expressions", """"requestId":"$requestId",$body""")
        return true
    }

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } answers { logged += secondArg<String>(); 0 }
        every { Log.i(any(), any()) } answers { logged += secondArg<String>(); 0 }
        every { Log.w(any(), any<String>()) } answers { logged += secondArg<String>(); 0 }
        coEvery { client.requestExpressions(any(), any()) } answers { listAnswer(firstArg()) }
        coEvery { client.startImport(any(), any()) } returns true
        coEvery { client.importPiece(any(), any(), any()) } returns true
        coEvery { client.addExpression(any(), any(), any(), any(), any()) } answers { arg<() -> Boolean>(4)().also { if (it) { sent++; onSend(firstArg()) } } }
        coEvery { client.removeExpression(any(), any(), any(), any()) } answers { sent++; onSend(firstArg()); true }
        page("ready")
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun page(type: String, body: String = """"x":0""") = bridge.onRawMessage("""{"v":1,"type":"$type",$body}""")
    private fun list(vararg names: String) = """"ok":true,"files":[${names.joinToString { """{"label":"x","path":"/characters/Ivy/$it"}""" }}]"""
    private fun answers(body: String): (String) -> Unit = { page("expressionResult", """"requestId":"$it",$body""") }
    private fun url(name: String) = "http://192.0.2.1:8000/characters/Ivy/$name"
    private fun picture(name: String) = ExpressionPicture(url(name), listOf("/characters/Ivy/$name"))
    private suspend fun add(mayReplace: Boolean = false) = repository.add("Ivy.png", Emotion.Joy, file, mayReplace)

    @Test
    fun `an empty list right after some pictures were shown is asked for twice`() = scope.runTest {
        lists += listOf(list(), list("joy.png?t=1"))
        assertEquals(ExpressionsResult.Loaded(mapOf(Emotion.Joy to picture("joy.png?t=1"))), repository.load("Ivy.png", hadSome = true))
        assertEquals(2, listsAsked)

        lists.clear()
        lists += list()
        assertEquals(ExpressionsResult.Loaded(emptyMap()), repository.load("Ivy.png", hadSome = false))
        assertEquals(3, listsAsked)
        assertEquals(ExpressionsResult.Loaded(emptyMap()), repository.load("Ivy.png", hadSome = true))
        assertEquals(5, listsAsked)

        mapOf("noAnswer" to ExpressionsResult.NoAnswer, "login" to ExpressionsResult.LoginRefused, "failed" to ExpressionsResult.Failed).forEach { (error, end) ->
            lists[0] = """"ok":false,"error":"$error""""
            assertEquals(end, repository.load("Ivy.png", hadSome = true))
        }
        assertFalse(logged.any { "Ivy" in it || "joy" in it })
    }

    @Test
    fun `an added picture has SillyTavern get its model, one that wasn't added doesn't`() = scope.runTest {
        lists += listOf(list(), list())
        onSend = answers(""""ok":false,"error":"failed"""")
        assertFalse(add().isDone)
        assertEquals(0, emotions.onceAsked)
        lists.clear()
        lists += listOf(list(), list("joy.webp?t=1"))
        onSend = answers(""""ok":true""")
        assertTrue(add().isDone)
        assertEquals(1, emotions.onceAsked)
    }

    @Test
    fun `whether SillyTavern itself asks the AI comes along with the list`() = scope.runTest {
        lists += list() + ""","asksAi":true"""
        assertEquals(ExpressionsResult.Loaded(emptyMap(), asksAi = true), repository.load("Ivy.png", hadSome = true))
        assertEquals("an empty list is still asked for twice", 2, listsAsked)
    }

    @Test
    fun `a picture is added to an empty place, and can replace an existing one when allowed`() = scope.runTest {
        lists += listOf(list(), list("joy.webp?t=1"))
        onSend = answers(""""ok":true""")
        assertEquals(ExpressionChange(true, mapOf(Emotion.Joy to picture("joy.webp?t=1"))), add())
        coVerify(exactly = 1) { client.startImport(any(), "webp") }
        coVerify(exactly = 1) { client.addExpression(any(), "Ivy.png", "joy", 3, any()) }
        coVerify(exactly = 0) { client.cancelImport(any()) }

        // Two within one second have the same address: what was loaded from it is forgotten.
        forgotten.clear()
        assertTrue(add(mayReplace = true).isDone)
        assertEquals(listOf(url("joy.webp?t=1")), forgotten)
    }

    @Test
    fun `nothing is sent over a picture the user doesn't know about, or when the list can't be read`() = scope.runTest {
        lists += list("joy.png?t=1")
        assertEquals(ExpressionChange(false, mapOf(Emotion.Joy to picture("joy.png?t=1"))), add())
        lists[0] = """"ok":false,"error":"noAnswer""""
        assertEquals(ExpressionChange(false, null, lostConnection = true), add(mayReplace = true))
        lists[0] = """"ok":false,"error":"login""""
        assertEquals(ExpressionChange(false, null), add(mayReplace = true))
        assertEquals(0, sent)
    }

    @Test
    fun `when an upload gets no answer, SillyTavern's list tells whether it arrived, and it isn't sent again`() = scope.runTest {
        lists += listOf(list("joy.png?t=1"), list("joy.webp?t=9"), list("joy.webp?t=9"))
        onSend = answers(""""ok":false,"error":"noAnswer"""")
        assertEquals(true to false, add(mayReplace = true).let { it.isDone to it.lostConnection })
        assertEquals(false to true, add(mayReplace = true).let { it.isDone to it.lostConnection })

        // The page starts again while the picture is on its way.
        onSend = { page("ready") }
        assertFalse(add(mayReplace = true).isDone)
        // No answer at all.
        onSend = {}
        assertFalse(add(mayReplace = true).isDone)
        assertEquals(4, sent)
        coVerify(exactly = 2) { client.cancelImport(any()) }
    }

    @Test
    fun `after a failed upload, another old picture of the same emotion doesn't count as the new one`() = scope.runTest {
        lists += listOf(list("joy.png?t=1", "joy-1.png?t=1"), list("joy-1.png?t=1"))
        onSend = answers(""""ok":false,"error":"failed"""")
        val change = add(mayReplace = true)
        assertFalse(change.isDone || change.lostConnection)
        assertEquals(url("joy-1.png?t=1"), change.now?.get(Emotion.Joy)?.url)
    }

    @Test
    fun `nothing is sent while the app is in the background, and the list is read again after it`() = scope.runTest {
        lists += list()
        onSend = answers(""""ok":true""")
        foreground.onStop(mockk())
        val first = async { add() }
        assertEquals(0 to 0, listsAsked to sent)
        foreground.onStart(mockk())
        assertTrue(first.await().isDone)
        assertEquals(1, sent)

        // Left while the picture is handed to the page.
        listsAsked = 0
        coEvery { client.importPiece(any(), any(), any()) } answers { foreground.onStop(mockk()); true } andThen true
        val second = async { add() }
        assertEquals(1 to 1, listsAsked to sent)
        foreground.onStart(mockk())
        assertTrue(second.await().isDone)
        assertEquals(3 to 2, listsAsked to sent)
    }

    @Test
    fun `a list or upload that Android cut off in the background is tried again once the app is back`() = scope.runTest {
        onSend = answers(""""ok":true""")
        lists += listOf(""""ok":false,"error":"noAnswer"""", list())
        coEvery { client.requestExpressions(any(), any()) } coAnswers {
            if (listsAsked == 0) foreground.onStop(mockk())
            listAnswer(firstArg())
        }
        val first = async { add() }
        assertEquals(0, sent)
        foreground.onStart(mockk())
        assertTrue(first.await().isDone)

        coEvery { client.startImport(any(), any()) } answers { foreground.onStop(mockk()); false } andThen true
        val second = async { add() }
        assertEquals(1, sent)
        foreground.onStart(mockk())
        assertTrue(second.await().isDone)
        assertEquals(2, sent)
    }

    @Test
    fun `an upload that was refused as the app was left goes out after the return, once the lease was checked`() = scope.runTest {
        lists += list()
        onSend = answers(""""ok":true""")
        coEvery { client.addExpression(any(), any(), any(), any(), any()) } answers {
            foreground.onStop(mockk())
            arg<() -> Boolean>(4)()
        } andThenAnswer { sent++; onSend(firstArg()); true }
        val adding = async { add() }
        val check = returnCheck.close()
        foreground.onStart(mockk())
        assertEquals(1 to 0, listsAsked to sent)
        returnCheck.open(check, 0)
        assertTrue(adding.await().isDone)
        assertEquals(1, sent)
    }

    @Test
    fun `a second picture waits until the first one is done`() = scope.runTest {
        lists += list()
        var first = ""
        onSend = { first = it }
        val joy = async { add() }
        onSend = answers(""""ok":true""")
        val anger = async { repository.add("Ivy.png", Emotion.Anger, file, mayReplace = false) }
        assertEquals(1, sent)
        answers(""""ok":true""")(first)
        assertTrue(joy.await().isDone && anger.await().isDone)
        assertEquals(2, sent)
    }

    @Test
    fun `an upload isn't sent to a server that was picked meanwhile`() = scope.runTest {
        lists += list("joy.png?t=1")
        coEvery { client.startImport(any(), any()) } answers { address.value = address.value.copy(baseUrl = "http://192.0.2.2:8000"); true }
        assertFalse(add(mayReplace = true).isDone)
        assertEquals(0, sent)
    }

    @Test
    fun `stopping an upload also cancels it in the page`() = scope.runTest {
        lists += list()
        onSend = {}
        val adding = async { add() }
        assertEquals(1, sent)
        adding.cancelAndJoin()
        coVerify(exactly = 1) { client.cancelImport(any()) }
    }

    @Test
    fun `all files of a picture are removed, and it is gone only when the list says so too`() = scope.runTest {
        val picture = ExpressionPicture(url("joy.png?t=1"), listOf("/characters/Ivy/joy.png?t=1", "/characters/Ivy/joy-1.png?t=1"))
        lists += list("anger.png?t=1")
        onSend = answers(""""ok":true""")
        assertTrue(repository.remove("Ivy.png", Emotion.Joy, picture).isDone)
        assertEquals(listOf(picture.url), forgotten)
        coVerify { client.removeExpression(any(), "Ivy.png", "joy", picture.paths) }

        lists[0] = list("joy-1.png?t=1")
        val left = repository.remove("Ivy.png", Emotion.Joy, picture)
        assertFalse(left.isDone)
        assertEquals(setOf(Emotion.Joy), left.now?.keys)

        // The answer got lost: a list with other pictures proves it, an empty one doesn't.
        onSend = answers(""""ok":false,"error":"noAnswer"""")
        lists[0] = list("anger.png?t=1")
        assertTrue(repository.remove("Ivy.png", Emotion.Joy, picture).isDone)
        lists[0] = list()
        assertFalse(repository.remove("Ivy.png", Emotion.Joy, picture).isDone)
        lists[0] = """"ok":false,"error":"noAnswer""""
        assertNull(repository.remove("Ivy.png", Emotion.Joy, picture).now)
    }
}
