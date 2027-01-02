package com.tiffles.travelingtavern.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.settings.SettingsKeys
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.model.expressions.ChatEmotion
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.EmotionPreparation
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import java.io.IOException
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class EmotionRepositoryImplTest {

    private class FakeDataStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        var failWrites = false
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (failWrites) throw IOException("no write")
            return transform(data.value).also { data.value = it }
        }
    }

    private val scope = TestScope(UnconfinedTestDispatcher())
    private val lease = LeaseStateStore()
    private val bridge = BridgeRepository(lease)
    private val client: BridgeClient = mockk(relaxed = true)
    private val home = ServerConfig("http://192.0.2.1:8000", username = null, hasPassword = false)
    private val address = MutableStateFlow(home)
    private val servers = mockk<ServerConfigRepository> { every { observe() } returns address }
    private val store = FakeDataStore()
    private val logged = mutableListOf<String>()

    /** What the page was told to watch, and the requests to get ready. */
    private val watches = mutableListOf<Pair<String?, Boolean>>()
    private val asked = mutableListOf<String>()
    private val states = mutableListOf<EmotionPreparation?>()
    private val repository by lazy { EmotionRepositoryImpl(bridge, client, lease, servers, store, scope.backgroundScope) }

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } answers { logged += secondArg<String>(); 0 }
        every { Log.i(any(), any()) } answers { logged += secondArg<String>(); 0 }
        every { Log.w(any(), any<String>()) } answers { logged += secondArg<String>(); 0 }
        every { Log.w(any(), any<String>(), any()) } answers { logged += secondArg<String>(); 0 }
        coEvery { client.watchEmotion(any(), any()) } answers { watches += firstArg<String?>() to secondArg<Boolean>(); true }
        coEvery { client.prepareEmotions(any()) } answers { asked += firstArg<String>(); true }
        page("ready")
        scope.backgroundScope.launch { repository.preparation.collect { states += it } }
        watches.clear()
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun page(type: String, body: String = """"x":0""") = bridge.onRawMessage("""{"v":1,"type":"$type",$body}""")
    private fun prepared(body: String) = page("emotionsPrepared", """"requestId":"${asked.last()}",$body""")
    private fun emotion(id: String = "Ivy.png", label: String? = "joy", score: Double = 0.8) =
        page("emotion", """"characterId":"$id","chatFile":"one","label":${label?.let { "\"$it\"" }},"score":$score""")

    @Test
    fun `the page is asked to watch for emotions while the app needs them, and again after a page load`() = scope.runTest {
        val got = mutableListOf<ChatEmotion>()
        val job = backgroundScope.launch { repository.emotionsOf("Ivy.png").collect { got += it } }
        assertEquals(listOf<Pair<String?, Boolean>>("Ivy.png" to false), watches)
        emotion(label = null)
        emotion()
        emotion(score = 0.05)
        emotion(id = "Max.png")
        assertEquals(listOf(null, Emotion.Joy, Emotion.Neutral).map { ChatEmotion("one", it) }, got)
        bridge.onPageStarted()
        page("ready")
        assertEquals("Ivy.png" to false, watches.last())
        job.cancel()
        assertEquals(null to false, watches.last())
        assertFalse(logged.any { "joy" in it || "Ivy" in it || "one" in it })
    }

    @Test
    fun `when two chats ask for emotions, the newer one is watched`() = scope.runTest {
        val first = backgroundScope.launch { repository.emotionsOf("Ivy.png").collect {} }
        backgroundScope.launch { repository.emotionsOf("Max.png").collect {} }
        assertEquals("Max.png", watches.last().first)
        val count = watches.size
        first.cancel()
        assertEquals("nothing changes for the page", count, watches.size)
    }

    @Test
    fun `getting ready is asked for once, and remembered for that server only`() = scope.runTest {
        repository.prepareOnce()
        repository.prepareOnce()
        assertEquals(1, asked.size)
        assertEquals(listOf(null, EmotionPreparation.Running), states)
        prepared(""""ok":true""")
        assertEquals(null, states.last())
        assertEquals(setOf(home.baseUrl), store.data.value[SettingsKeys.EMOTIONS_READY])
        repository.prepareOnce()
        assertEquals(1, asked.size)
        backgroundScope.launch { repository.emotionsOf("Ivy.png").collect {} }
        assertEquals("Ivy.png" to true, watches.last())

        address.value = home.copy(baseUrl = "http://192.0.2.2:8000")
        repository.prepareOnce()
        assertEquals(2, asked.size)
    }

    @Test
    fun `an error is told apart from no answer, and only Try again asks again`() = scope.runTest {
        repository.prepareOnce()
        prepared(""""ok":false,"error":"failed"""")
        assertEquals(EmotionPreparation.Failed, states.last())
        repository.prepareOnce()
        assertEquals(1, asked.size)
        repository.prepareAgain()
        repository.prepareAgain()
        assertEquals(2, asked.size)
        prepared(""""ok":false,"error":"noAnswer"""")
        assertEquals(EmotionPreparation.NoAnswer, states.last())
    }

    @Test
    fun `a page reload or no answer in time counts as no answer, not as a failed download`() = scope.runTest {
        repository.prepareOnce()
        bridge.onPageStarted()
        assertEquals(EmotionPreparation.NoAnswer, states.last())
        page("ready")
        repository.prepareAgain()
        advanceTimeBy(9.minutes)
        assertEquals(EmotionPreparation.Running, states.last())
        advanceTimeBy(2.minutes)
        assertEquals(EmotionPreparation.NoAnswer, states.last())
    }

    @Test
    fun `Try again without a page asks nothing, and doesn't carry over to another server`() = scope.runTest {
        repository.prepareOnce()
        bridge.onPageStarted()
        repository.prepareAgain()
        assertEquals(EmotionPreparation.NoAnswer, states.last())
        address.value = home.copy(baseUrl = "http://192.0.2.2:8000")
        page("ready")
        assertEquals(1, asked.size)
        assertEquals(null, store.data.value[SettingsKeys.EMOTIONS_READY])
    }

    @Test
    fun `an emotion that arrives in a chat also shows that the model is ready`() = scope.runTest {
        repository.prepareOnce()
        prepared(""""ok":false,"error":"noAnswer"""")
        page("emotionsReady")
        assertEquals(null, states.last())
        assertEquals(setOf(home.baseUrl), store.data.value[SettingsKeys.EMOTIONS_READY])
    }

    @Test
    fun `the answer of one server is neither shown nor saved for another`() = scope.runTest {
        repository.prepareOnce()
        address.value = home.copy(baseUrl = "http://192.0.2.2:8000")
        assertEquals(null, states.last())
        prepared(""""ok":true""")
        assertEquals(setOf(home.baseUrl), store.data.value[SettingsKeys.EMOTIONS_READY])
    }

    @Test
    fun `when the settings can't be written, the emotion model still counts as ready`() = scope.runTest {
        store.failWrites = true
        repository.prepareOnce()
        prepared(""""ok":true""")
        assertEquals(null, states.last())
    }
}
