package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.mappers.toDto
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.pictures.MomentDescriber
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.PictureShape
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class PictureRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val repository = PictureRepositoryImpl(bridge, client)
    private val logged = mutableListOf<String>()
    private var requestId = ""

    private val fast = PictureProfile(
        "a", "Fast", PictureService.OpenRouter, PictureModel("v/m", "Model M", takesPortrait = true), PictureShape.Wide, "ink"
    )
    private val fastJson = """{"id":"a","name":"Fast","service":"openrouter","model":"v/m","modelName":"Model M",""" +
        """"takesPortrait":true,"shape":"wide","style":"ink"}"""

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } answers { logged += secondArg<String>(); 0 }
        every { Log.w(any(), any<String>()) } answers { logged += secondArg<String>(); 0 }
        coEvery { client.savePictureProfile(any(), any(), any()) } answers { requestId = firstArg(); true }
        coEvery { client.deletePictureProfile(any(), any(), any()) } answers { requestId = firstArg(); true }
        coEvery { client.requestPictureModels(any(), any()) } answers { requestId = firstArg(); true }
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun page(type: String, body: String) = bridge.onRawMessage("""{"v":1,"type":"$type",$body}""")

    private fun report(profiles: String, defaultId: String = "a") = page(
        "pictureSettings", """"isSupported":true,"isNewer":false,"profiles":[$profiles],"defaultId":"$defaultId","keys":["google","new one"]"""
    )

    @Test
    fun `the picture settings come from the page, without services this version of the app doesn't know`() {
        assertNull(repository.settings.value)
        report("$fastJson,${fastJson.replace("openrouter", "later").replace("\"a\"", "\"b\"")}")
        assertEquals(PictureSettings(profiles = listOf(fast), defaultId = "a", keys = setOf(PictureService.Google)), repository.settings.value)
        report("", defaultId = "")
        assertEquals(PictureSettings(keys = setOf(PictureService.Google)), repository.settings.value)
        page("pictureSettings", """"isSupported":false""")
        assertFalse(repository.settings.value!!.isSupported)
        bridge.onPageState(PageState.Error(PageError.SignInRequired))
        assertNull(repository.settings.value)
    }

    @Test
    fun `a saved profile is sent to the page with the same fields it came with`() {
        val dto = Json.encodeToString(BridgeMessage.PictureSettings.Profile.serializer(), fast.toDto())
        assertEquals(Json.parseToJsonElement(fastJson), Json.parseToJsonElement(dto))
    }

    @Test
    fun `Looks, describers and full SillyTavern's own setup are read, and sent back the same way`() {
        page(
            "pictureSettings",
            """"isSupported":true,"profiles":[{"id":"f","name":"Full","service":"sillytavern","model":"","modelName":"","takesPortrait":false,""" +
                """"shape":"tall","style":"","describer":"d1"}],"defaultId":"f","looks":{"Theo.png":"a beard"},"describers":[{"id":"d1","name":"Cheap one"}]"""
        )
        val full = PictureProfile("f", "Full", PictureService.FullSillyTavern, PictureModel.None, describer = "d1")
        val expected = PictureSettings(
            profiles = listOf(full), defaultId = "f", looks = mapOf("Theo.png" to "a beard"), describers = listOf(MomentDescriber("d1", "Cheap one"))
        )
        assertEquals(expected, repository.settings.value)
        assertEquals("d1", full.toDto().describer)
        assertEquals("sillytavern", full.toDto().service)
    }

    @Test
    fun `Looks goes to the page, also empty, and is never logged`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.savePictureLooks(any(), any(), any()) } answers { requestId = firstArg(); true }
        report("", defaultId = "")
        for (looks in listOf("a secret scar", "")) {
            val change = async { repository.saveLooks("Theo.png", looks) }
            page("pictureSettingsResult", """"requestId":"$requestId","ok":true""")
            assertEquals(PictureChange.Saved, change.await())
            coVerify(exactly = 1) { client.savePictureLooks(any(), "Theo.png", looks) }
        }
        assertFalse(logged.any { "secret" in it })
    }

    @Test
    fun `a save ends as the page says, or fails without an answer`() = runTest(UnconfinedTestDispatcher()) {
        report("", defaultId = "")
        val ends = mapOf(
            """"ok":true""" to PictureChange.Saved,
            """"ok":false,"error":"newer"""" to PictureChange.Newer,
            """"ok":false,"error":"failed"""" to PictureChange.Failed
        )
        ends.forEach { (answer, expected) ->
            val change = async { repository.save(fast, "made-up") }
            page("pictureSettingsResult", """"requestId":"another","ok":true""")
            assertTrue(change.isActive)
            page("pictureSettingsResult", """"requestId":"$requestId",$answer""")
            assertEquals(expected, change.await())
        }
        coVerify(exactly = 3) { client.savePictureProfile(any(), fast, "made-up") }
        val late = async { repository.save(fast) }
        advanceTimeBy(PictureRepositoryImpl.SAVE_LIMIT + 1.seconds)
        assertEquals(PictureChange.Failed, late.await())
        val reloaded = async { repository.save(fast) }
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        assertEquals(PictureChange.Failed, reloaded.await())
    }

    @Test
    fun `deleting the default names the next one`() = runTest(UnconfinedTestDispatcher()) {
        report("$fastJson,${fastJson.replace("\"a\"", "\"b\"")}")
        val change = async { repository.delete("a") }
        page("pictureSettingsResult", """"requestId":"$requestId","ok":true""")
        assertEquals(PictureChange.Saved, change.await())
        coVerify { client.deletePictureProfile(any(), "a", "b") }
    }

    @Test
    fun `a service's models are read without repeats, or the read fails`() = runTest(UnconfinedTestDispatcher()) {
        val models = async { repository.loadModels(PictureService.OpenRouter) }
        coVerify(exactly = 0) { client.requestPictureModels(any(), any()) }
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        val item = """{"id":"m","name":"M","takesPortrait":false,"answersText":true}"""
        page("pictureModels", """"requestId":"$requestId","ok":true,"models":[$item,$item]""")
        assertEquals(listOf(PictureModel("m", "M", takesPortrait = false, answersText = true)), models.await().getOrNull())
        val failed = async { repository.loadModels(PictureService.Google) }
        page("pictureModels", """"requestId":"$requestId","ok":false""")
        assertTrue(failed.await().isFailure)
        val late = async { repository.loadModels(PictureService.Google) }
        advanceTimeBy(PictureRepositoryImpl.LIST_LIMIT + 1.seconds)
        assertTrue(late.await().isFailure)
    }

    @Test
    fun `keys, names, styles and models never show in the log or in a message's text`() = runTest(UnconfinedTestDispatcher()) {
        report(fastJson)
        val change = async { repository.save(fast, "made-up") }
        page("pictureSettingsResult", """"requestId":"$requestId","ok":false,"error":"failed"""")
        change.await()
        verify(atLeast = 1) { Log.d(any(), any()) }
        val texts = logged + fast.toDto().toString()
        assertTrue(texts.none { text -> listOf("made-up", "Fast", "ink", "v/m").any { it in text } })
    }
}
