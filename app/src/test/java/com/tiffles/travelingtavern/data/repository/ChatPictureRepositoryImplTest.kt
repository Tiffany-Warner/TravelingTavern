package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.mappers.pictureUrl
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.MomentToCheck
import com.tiffles.travelingtavern.domain.model.pictures.OpenPicture
import com.tiffles.travelingtavern.domain.model.pictures.PictureCardTap
import com.tiffles.travelingtavern.domain.model.pictures.PictureKind
import com.tiffles.travelingtavern.domain.model.pictures.PictureRemoval
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureToChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.ShownPicture
import com.tiffles.travelingtavern.domain.model.pictures.UndescribedMoment
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ChatPictureRepositoryImplTest {

    private val lease = LeaseStateStore()
    private val bridge = BridgeRepository(lease)
    private val client: BridgeClient = mockk(relaxed = true)
    private val logged = mutableListOf<String>()
    private val dispatcher = UnconfinedTestDispatcher()
    private val chat = ChatRef("Theo.png", "Theo - 1")
    private val wish = PictureWish(PictureKind.Other, "a", "a red boat at night", isCharacterInIt = false)
    private var requestId = ""
    private val servers = mockk<ServerConfigRepository> { every { observe() } returns flowOf(ServerConfig("http://192.0.2.1:8000", username = null, hasPassword = false)) }

    private fun picture(name: String) = """{"path":"/user/images/Theo & Co/$name","shows":"shows $name"}"""

    private fun message(index: Int, vararg names: String) =
        """"characterId":"Theo.png","chatFile":"Theo - 1","sendDate":"d1","name":"Theo","index":$index,"messageId":4,"isHidden":true,"pictures":[${names.joinToString { picture(it) }}]"""

    private fun open(index: Int, vararg names: String) = OpenPicture(
        chat, "d1", "Theo", index, names.map { ShownPicture("/user/images/Theo & Co/$it", "http://192.0.2.1:8000/user/images/Theo%20&%20Co/$it", "shows $it") },
        messageId = 4, isHidden = true
    )

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } answers { logged += secondArg<String>(); 0 }
        every { Log.w(any(), any<String>()) } answers { logged += secondArg<String>(); 0 }
        coEvery { client.makePicture(any(), any(), any()) } answers { requestId = firstArg(); true }
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun TestScope.repository() = ChatPictureRepositoryImpl(bridge, client, lease, servers, backgroundScope)

    private fun page(type: String, body: String = """"x":0""") = bridge.onRawMessage("""{"v":1,"type":"$type",$body}""")

    private fun state(making: Boolean, describing: Boolean = false, problem: String? = null) =
        page("pictureState", """"isMaking":$making,"isDescribing":$describing""" + problem?.let { ""","problem":$it""" }.orEmpty())

    @Test
    fun `a picture is asked for once, and each refusal has its own result`() = runTest(dispatcher) {
        val repository = repository()
        val ends = mapOf(
            """"ok":true""" to PictureStart.Begun,
            """"ok":false,"error":"making"""" to PictureStart.AlreadyMaking,
            """"ok":false,"error":"stale"""" to PictureStart.Stale,
            """"ok":false,"error":"loading"""" to PictureStart.ChatLoading,
            """"ok":false,"error":"notLoaded"""" to PictureStart.ChatNotLoaded,
            """"ok":false,"error":"busy"""" to PictureStart.Busy,
            """"ok":false,"error":"notConnected"""" to PictureStart.NotConnected,
            """"ok":false,"error":"memoryBusy"""" to PictureStart.MemoryBooksWorking,
            """"ok":false,"error":"failed"""" to PictureStart.Failed,
            """"ok":false,"error":"something new"""" to PictureStart.Failed
        )
        ends.forEach { (answer, expected) ->
            val start = async { repository.make(chat, wish) }
            page("pictureResult", """"requestId":"another","ok":true""")
            assertTrue(start.isActive)
            page("pictureResult", """"requestId":"$requestId",$answer""")
            assertEquals(expected, start.await())
        }
        coVerify(exactly = ends.size) { client.makePicture(any(), chat, wish) }
    }

    @Test
    fun `no answer, a page restart and a refused command all count as not started`() = runTest(dispatcher) {
        val repository = repository()
        val late = async { repository.make(chat, wish) }
        advanceTimeBy(ChatPictureRepositoryImpl.START_LIMIT + 1.seconds)
        assertEquals(PictureStart.Failed, late.await())
        val reloaded = async { repository.make(chat, wish) }
        page("ready")
        assertEquals(PictureStart.Failed, reloaded.await())
        coEvery { client.makePicture(any(), any(), any()) } returns false
        assertEquals(PictureStart.Failed, repository.make(chat, wish))
    }

    @Test
    fun `whether a picture is being made follows the page, and ends with a page load`() = runTest(dispatcher) {
        val repository = repository()
        assertFalse(repository.isMaking.first())
        state(making = true, describing = true)
        assertTrue(repository.isMaking.first())
        bridge.onPageStarted()
        assertFalse(repository.isMaking.first())
    }

    @Test
    fun `each reason the moment couldn't be described is told apart`() = runTest(dispatcher) {
        val repository = repository()
        val causes = mapOf(
            """"error":"background"""" to DraftFailure(DraftFailureCause.InBackground),
            """"error":"late"""" to DraftFailure(DraftFailureCause.TimedOut),
            """"error":"noAnswer"""" to DraftFailure(DraftFailureCause.ConnectionLost),
            """"error":"reloaded"""" to DraftFailure(DraftFailureCause.PageReloaded),
            """"error":"empty"""" to DraftFailure(DraftFailureCause.Empty),
            """"error":"failed"""" to DraftFailure(DraftFailureCause.Unknown),
            """"error":"failed","status":429,"words":"Slow down, please"""" to DraftFailure(DraftFailureCause.TooManyRequests, "Slow down, please"),
            """"error":"failed","serverStatus":500,"words":"Internal Server Error"""" to DraftFailure(DraftFailureCause.Unknown)
        )
        causes.forEach { (facts, failure) ->
            state(making = false, problem = """{"id":"p1","ok":false,$facts}""")
            assertEquals(UndescribedMoment("p1", failure), repository.undescribed.first())
        }
        state(making = false, problem = """{"id":"p1","ok":false,"error":"profileGone"}""")
        assertEquals("the connection profile is gone", UndescribedMoment("p1", failure = null), repository.undescribed.first())
        // The same failure again is news: its card needs the words again.
        state(making = false, problem = """{"id":"p1","tries":2,"ok":false,"error":"empty"}""")
        assertEquals(UndescribedMoment("p1", DraftFailure(DraftFailureCause.Empty), tries = 2), repository.undescribed.first())
        state(making = false)
        assertNull(repository.undescribed.first())
        assertFalse(logged.any { "Slow down" in it })
        repository.explain(UndescribedMoment("p1", DraftFailure(DraftFailureCause.Empty)), listOf("One", "Two"))
        coVerify { client.explainPicture("p1", listOf("One", "Two")) }
    }

    @Test
    fun `Stop, Describe it and a refusal on a picture's card are passed on`() = runTest(dispatcher) {
        val taps = mutableListOf<PictureCardTap>()
        val repository = repository()
        backgroundScope.launch(dispatcher) { repository.cardTaps.collect { taps += it } }
        page("pictureStopped")
        page("pictureDescribe", """"isSent":true,"isInIt":false""")
        page("pictureRefused", """"error":"busy"""")
        assertEquals(listOf(PictureCardTap.Stopped, PictureCardTap.DescribeIt(isAskedFor = true, isCharacterInIt = false), PictureCardTap.Refused(PictureStart.Busy)), taps)
    }

    @Test
    fun `a picture stopped by leaving the app doesn't show as a reply that was cut off`() = runTest(dispatcher) {
        repository()
        state(making = true, describing = true)
        lease.onReplyInterrupted()
        assertFalse(lease.replyInterrupted.value)

        // The page said so first.
        state(making = true, describing = false)
        state(making = true, describing = true)
        state(making = false, problem = """{"id":"p1","error":"background"}""")
        lease.onReplyInterrupted()
        assertFalse(lease.replyInterrupted.value)

        // Making it, with nothing else running.
        state(making = true)
        lease.onReplyInterrupted()
        assertFalse(lease.replyInterrupted.value)
    }

    @Test
    fun `a reply that is cut off is still reported, even while a picture is made`() = runTest(dispatcher) {
        repository()
        state(making = true)
        page("generationState", """"running":true""")
        lease.onReplyInterrupted()
        assertTrue(lease.replyInterrupted.value)
        lease.onReplyInterruptedShown()

        state(making = true, describing = true)
        lease.onReplyInterrupted()
        state(making = false, problem = """{"id":"p1","error":"background"}""")
        lease.onReplyInterrupted()
        assertTrue(lease.replyInterrupted.value)
    }

    @Test
    fun `a picture's description never shows in the log`() {
        assertFalse("red boat" in wish.toString())
    }

    @Test
    fun `a tapped picture opens with its address, but not one from outside SillyTavern's images`() = runTest(dispatcher) {
        val opened = mutableListOf<OpenPicture>()
        backgroundScope.launch(dispatcher) { repository().opened.toList(opened) }
        page("pictureOpened", message(1, "a.jpg", "b.jpg"))
        page("pictureOpened", message(2, "a.jpg", "b.jpg"))
        page("pictureOpened", message(0))
        page("pictureOpened", message(0, "../../../secrets.json"))
        assertEquals(listOf(open(1, "a.jpg", "b.jpg")), opened)
        assertFalse(logged.any { "a.jpg" in it || "Theo" in it })
    }

    @Test
    fun `a hash sign in a file name is encoded only once in the address`() {
        val address = "http://192.0.2.1:8000/user/images/Theo%20%231/a.png"
        assertEquals(address, pictureUrl("http://192.0.2.1:8000", "/user/images/Theo %231/a.png"))
        assertEquals(address, pictureUrl("http://192.0.2.1:8000", "/user/images/Theo #1/a.png"))
    }

    @Test
    fun `deleting a picture gives the ones that are left, or none, or why it failed`() = runTest(dispatcher) {
        coEvery { client.deletePicture(any(), any()) } answers { requestId = firstArg(); true }
        val repository = repository()
        val ends = mapOf(
            """"ok":true,"picture":{${message(0, "a.jpg")}}""" to PictureRemoval.Done(open(0, "a.jpg")),
            """"ok":true""" to PictureRemoval.Done(null),
            """"ok":false,"error":"busy"""" to PictureRemoval.NotDone(PictureStart.Busy),
            """"ok":false,"error":"failed"""" to PictureRemoval.NotDone(PictureStart.Failed)
        )
        ends.forEach { (answer, expected) ->
            val end = async { repository.delete(open(1, "a.jpg", "b.jpg")) }
            page("pictureDeleted", """"requestId":"$requestId",$answer""")
            assertEquals(expected, end.await())
        }
        val reloaded = async { repository.delete(open(0, "a.jpg")) }
        page("ready")
        assertEquals(PictureRemoval.NotDone(PictureStart.Failed), reloaded.await())
    }

    @Test
    fun `a full message can't get another picture`() = runTest(dispatcher) {
        coEvery { client.changePicture(any(), any(), any()) } answers { requestId = firstArg(); true }
        val change = PictureToChange.InMessage(chat, "d1", "Theo", "a red boat")
        val end = async { repository().change(change, "a blue boat") }
        page("pictureResult", """"requestId":"$requestId","ok":false,"error":"full"""")
        assertEquals(PictureStart.Full, end.await())
        coVerify(exactly = 1) { client.changePicture(any(), change, "a blue boat") }
    }

    @Test
    fun `a described moment waits for the user's check until the picture is made or dropped`() = runTest(dispatcher) {
        val repository = repository()
        val check = """"id":"p1","characterId":"Theo.png","chatFile":"Theo - 1","profileId":"a","isSelfie":true,"outfit":"a coat","scene":"a pier""""
        page("pictureState", """"isMaking":false,"check":{$check}""")
        assertEquals(MomentToCheck("p1", chat, "a", isSelfie = true, outfit = "a coat", scene = "a pier"), repository.toCheck.first())
        state(making = false)
        assertNull(repository.toCheck.first())
        assertFalse(logged.any { "coat" in it })
    }

    @Test
    fun `the taps that open a sheet are passed on with what they are about`() = runTest(dispatcher) {
        val taps = mutableListOf<PictureCardTap>()
        backgroundScope.launch(dispatcher) { repository().cardTaps.toList(taps) }
        page("pictureSetUp", """"characterId":"Theo.png","chatFile":"Theo - 1","isSelfie":true""")
        page("pictureChange", """"cardId":"c1","name":"Theo","shows":"a boat","characterId":"Theo.png","chatFile":"Theo - 1"""")
        val failed = PictureToChange.Failed(chat, "c1", "Theo", "a boat")
        assertEquals(listOf(PictureCardTap.SetUp(chat, isSelfie = true), PictureCardTap.ChangeIt(failed)), taps)
    }
}
