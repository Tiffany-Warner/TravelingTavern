package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.media.LoadedPictures
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.model.pictures.GalleryPicture
import com.tiffles.travelingtavern.domain.model.pictures.GalleryResult
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GalleryRepositoryImplTest {

    private val lease = LeaseStateStore()
    private val bridge = BridgeRepository(lease)
    private val client: BridgeClient = mockk(relaxed = true)
    private val servers = mockk<ServerConfigRepository> { every { observe() } returns flowOf(ServerConfig("http://192.0.2.1:8000", username = null, hasPassword = false)) }
    private val forgotten = mutableListOf<String>()
    private val loaded = object : LoadedPictures {
        override suspend fun forget(url: String) {
            forgotten += url
        }
    }
    private val repository = GalleryRepositoryImpl(bridge, client, lease, servers, loaded)
    private val logged = mutableListOf<String>()
    private val asked = mutableListOf<String>()
    private var isSent = true
    private val dispatcher = UnconfinedTestDispatcher()
    private val picture = GalleryPicture("user/images/Theo/a.png", "/user/images/Theo/a.png", "http://192.0.2.1:8000/user/images/Theo/a.png")

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } answers { logged += secondArg<String>(); 0 }
        every { Log.w(any(), any<String>()) } answers { logged += secondArg<String>(); 0 }
        coEvery { client.requestGallery(any(), any()) } answers { asked += firstArg<String>(); isSent }
        coEvery { client.deleteFromGallery(any(), any()) } answers { asked += firstArg<String>(); isSent }
        page("ready")
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun page(type: String, body: String = """"x":0""") = bridge.onRawMessage("""{"v":1,"type":"$type",$body}""")
    private fun answer(body: String, id: String = asked.last()) = page("gallery", """"requestId":"$id",$body""")

    @Test
    fun `special characters in a folder name are encoded in the address, and the plain path is kept for deleting`() = runTest(dispatcher) {
        val load = async { repository.load("Theo.png") }
        answer(""""ok":true,"files":["user/images/other/x.png"]""", id = "another")
        assertTrue(load.isActive)
        answer(""""ok":true,"files":["user/images/Zoé B/100% #1.png","user/images/Theo/a.png"]""")
        val pictures = (load.await() as GalleryResult.Loaded).pictures
        assertEquals("http://192.0.2.1:8000/user/images/Zo%C3%A9%20B/100%2525%20%231.png", pictures[0].url)
        assertEquals("user/images/Zoé B/100% #1.png", pictures[0].file)
        assertEquals("/user/images/Zoé B/100%25 #1.png", pictures[0].path)
        assertEquals(picture, pictures[1])
        assertFalse(logged.any { "Theo" in it || "Zo" in it || ".png" in it })
        assertFalse("Theo" in picture.toString())
    }

    @Test
    fun `an empty gallery, no answer, a refused login and a failure are told apart`() = runTest(dispatcher) {
        val ends = mapOf(
            """"ok":true,"files":[]""" to GalleryResult.Loaded(emptyList()),
            """"ok":false,"error":"noAnswer"""" to GalleryResult.NoAnswer,
            """"ok":false,"error":"login"""" to GalleryResult.LoginRefused,
            """"ok":false,"error":"failed"""" to GalleryResult.Failed
        )
        ends.forEach { (body, expected) ->
            val load = async { repository.load("Theo.png") }
            answer(body)
            assertEquals(expected, load.await())
        }
        assertEquals(GalleryResult.NoAnswer, repository.load("Theo.png"))
    }

    @Test
    fun `when the page restarts during a load, the gallery is asked for again`() = runTest(dispatcher) {
        val load = async { repository.load("Theo.png") }
        page("ready")
        assertEquals(2, asked.size)
        answer(""""ok":true""")
        assertEquals(GalleryResult.Loaded(emptyList()), load.await())
    }

    @Test
    fun `when the lease check refuses a load, it is asked for again after the page's next report`() = runTest(dispatcher) {
        isSent = false
        val load = async { repository.load("Theo.png") }
        assertEquals(1, asked.size)
        isSent = true
        page("leaseState", """"state":"holder","reason":null,"pageId":"t1.l1","epoch":1,"busy":false,"connected":true,"origin":"http://192.0.2.1:8000"""")
        assertEquals(2, asked.size)
        answer(""""ok":true""")
        assertEquals(GalleryResult.Loaded(emptyList()), load.await())

        isSent = false
        assertEquals(GalleryResult.NoAnswer, repository.load("Theo.png"))
        assertEquals(3, asked.size)
    }

    @Test
    fun `a deleted picture is forgotten, one that isn't deleted stays`() = runTest(dispatcher) {
        page("ready")
        val gone = async { repository.delete(picture) }
        page("galleryDeleted", """"requestId":"${asked.last()}","ok":true""")
        assertTrue(gone.await())
        assertEquals(listOf(picture.url), forgotten)
        coVerify { client.deleteFromGallery(any(), "user/images/Theo/a.png") }

        val failed = async { repository.delete(picture) }
        page("galleryDeleted", """"requestId":"${asked.last()}","ok":false""")
        assertFalse(failed.await())
        val reloaded = async { repository.delete(picture) }
        page("ready")
        assertFalse(reloaded.await())
        assertFalse(repository.delete(picture))
        assertEquals(1, forgotten.size)
    }

    @Test
    fun `a delete fails without being sent when the page never gets ready`() = runTest(dispatcher) {
        bridge.onPageStarted()
        assertFalse(repository.delete(picture))
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `a delete waits for a page that still loads`() = runTest(dispatcher) {
        bridge.onPageStarted()
        val gone = async { repository.delete(picture) }
        assertEquals(emptyList<String>(), asked)
        page("ready")
        assertEquals(1, asked.size)
        page("galleryDeleted", """"requestId":"${asked.last()}","ok":true""")
        assertTrue(gone.await())
    }
}
