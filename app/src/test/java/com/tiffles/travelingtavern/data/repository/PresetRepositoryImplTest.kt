package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.presets.PresetNameError
import com.tiffles.travelingtavern.domain.model.presets.PresetRename
import com.tiffles.travelingtavern.domain.model.presets.PresetSwitch
import com.tiffles.travelingtavern.domain.model.presets.Presets
import com.tiffles.travelingtavern.domain.model.presets.SavedRules
import com.tiffles.travelingtavern.domain.model.presets.UnsavedChanges
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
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
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class PresetRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val repository = PresetRepositoryImpl(bridge, client, mockk(relaxed = true))
    private var requestId = ""

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        coEvery { client.requestPresets() } returns true
        coEvery { client.selectPreset(any(), any(), any()) } answers { requestId = firstArg(); true }
        coEvery { client.renamePreset(any(), any(), any()) } answers { requestId = firstArg(); true }
        coEvery { client.requestRenameOutcome(any(), any(), any()) } answers { requestId = firstArg(); true }
        page("ready")
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun page(type: String, body: String = "") = bridge.onRawMessage("""{"v":1,"type":"$type"$body}""")
    private fun result(body: String) = page("presetResult", ""","requestId":"$requestId",$body""")
    private fun names(old: Boolean, new: Boolean) =
        page("presetNames", ""","requestId":"$requestId","ok":true,"hasOld":$old,"hasNew":$new""")

    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(), testBody = body)

    @Test
    fun `the list of presets is kept until the user is signed out, and its names are never logged`() = test {
        assertNull(repository.presets.first())
        val read = async { repository.refresh() }
        page("presets", ""","isChatCompletion":true,"apiName":"Chat Completion","names":["Default","Secret"],"selected":"Secret"""")
        assertTrue(read.await())
        assertEquals(Presets(listOf("Default", "Secret"), "Secret", true, "Chat Completion"), repository.presets.first())
        page("presets", ""","isChatCompletion":false,"apiName":"Text","names":[],"selected":null""")
        assertEquals(Presets(emptyList(), null, false, "Text"), repository.presets.first())
        verify(exactly = 0) { Log.d(any(), match { "Secret" in it }) }

        bridge.onPageState(PageState.Error(PageError.Unreachable))
        assertTrue(repository.presets.first() != null)
        bridge.onPageState(PageState.Error(PageError.SignInRequired))
        assertNull(repository.presets.first())
    }

    @Test
    fun `reading ends after 15 seconds`() = test {
        val read = async { repository.refresh() }
        advanceTimeBy(PresetRepositoryImpl.READ_LIMIT + 1.milliseconds)
        assertFalse(read.await())
    }

    @Test
    fun `the time a page takes to load doesn't count`() = test {
        val loading = BridgeRepository(LeaseStateStore())
        val read = async { PresetRepositoryImpl(loading, client, mockk(relaxed = true)).refresh() }
        advanceTimeBy(PresetRepositoryImpl.READ_LIMIT * 3)
        assertTrue(read.isActive)
        loading.onRawMessage("""{"v":1,"type":"ready"}""")
        advanceTimeBy(PresetRepositoryImpl.READ_LIMIT + 1.milliseconds)
        assertFalse(read.await())
    }

    @Test
    fun `each answer to a switch of presets is told apart`() = test {
        val answers = mapOf(
            """"ok":true""" to PresetSwitch.Done,
            """"ok":false,"error":"unsaved"""" to PresetSwitch.HasUnsavedChanges,
            """"ok":false,"error":"copyFailed"""" to PresetSwitch.CopyFailed,
            """"ok":false,"error":"busy"""" to PresetSwitch.Failed,
            """"ok":false,"error":"failed"""" to PresetSwitch.Failed
        )
        answers.forEach { (body, expected) ->
            val switch = async { repository.use("A") }
            result(body)
            assertEquals(expected, switch.await())
        }
        coVerify { client.selectPreset(any(), "A", null) }
        listOf(UnsavedChanges.SaveCopy to "keep", UnsavedChanges.Drop to "drop").forEach { (changes, wire) ->
            val switch = async { repository.use("A", changes) }
            result(""""ok":true""")
            switch.await()
            coVerify { client.selectPreset(any(), "A", wire) }
        }
    }

    @Test
    fun `a switch fails after 20 seconds, one that saves a copy after 40, or when the page restarts`() = test {
        val plain = async { repository.use("A") }
        val withCopy = async { repository.use("A", UnsavedChanges.SaveCopy) }
        advanceTimeBy(PresetRepositoryImpl.SWITCH_LIMIT + 1.milliseconds)
        assertEquals(PresetSwitch.Failed, plain.await())
        assertFalse(withCopy.isCompleted)
        advanceTimeBy(PresetRepositoryImpl.COPY_LIMIT)
        assertEquals(PresetSwitch.Failed, withCopy.await())
        val reloaded = async { repository.use("A") }
        page("ready")
        assertEquals(PresetSwitch.Failed, reloaded.await())
    }

    @Test
    fun `a switch or rename refused by the lease is reported as refused`() = test {
        coEvery { client.selectPreset(any(), any(), any()) } returns false
        coEvery { client.renamePreset(any(), any(), any()) } returns false
        assertEquals(PresetSwitch.Refused, repository.use("A"))
        assertEquals(PresetRename.Refused, repository.rename("A", "B"))
    }

    @Test
    fun `a rename with a clear answer doesn't read the list`() = test {
        val answers = mapOf(
            """"ok":true""" to PresetRename.Done,
            """"ok":false,"error":"empty"""" to PresetRename.NameRefused(PresetNameError.Empty),
            """"ok":false,"error":"taken"""" to PresetRename.NameRefused(PresetNameError.Taken),
            """"ok":false,"error":"same"""" to PresetRename.NameRefused(PresetNameError.OnlyCaseOrAccents),
            """"ok":false,"error":"both"""" to PresetRename.BothThere,
            """"ok":false,"error":"busy"""" to PresetRename.Failed,
            """"ok":false,"error":"failed"""" to PresetRename.Failed
        )
        answers.forEach { (body, expected) ->
            val rename = async { repository.rename("A", "B") }
            result(body)
            assertEquals(expected, rename.await())
        }
        coVerify(exactly = 0) { client.requestRenameOutcome(any(), any(), any()) }
    }

    @Test
    fun `after an unclear rename, the server's list of presets decides, asked for once`() = test {
        val unclear = listOf<TestScope.() -> Unit>(
            { result(""""ok":false,"error":"unsure"""") },
            { advanceTimeBy(PresetRepositoryImpl.RENAME_LIMIT + 1.milliseconds) },
            { page("ready") }
        )
        val outcomes = listOf(
            (true to false) to PresetRename.Failed,
            (false to true) to PresetRename.Done,
            (true to true) to PresetRename.BothThere,
            (false to false) to PresetRename.Unknown
        )
        unclear.forEach { end ->
            outcomes.forEach { (there, expected) ->
                val rename = async { repository.rename("A", "B") }
                end()
                names(there.first, there.second)
                assertEquals(expected, rename.await())
            }
        }
        coVerify(exactly = unclear.size * outcomes.size) { client.renamePreset(any(), "A", "B") }
        coVerify(exactly = unclear.size * outcomes.size) { client.requestRenameOutcome(any(), "A", "B") }
    }

    @Test
    fun `a preset's text rules are read, and each reason they can't be is told apart`() = test {
        coEvery { client.requestPresetRules(any(), any()) } answers { requestId = firstArg(); true }
        val read = async { repository.rules("A") }
        page("presetRules", ""","requestId":"$requestId","ok":true,"rules":[{"scriptName":"Hide"},{"disabled":true}]""")
        val rules = (read.await() as SavedRules.Read).rules
        assertEquals("Hide" to 1, rules.rules.single().name to rules.offInFile)

        val refused = async { repository.rules("A") }
        page("presetRules", ""","requestId":"$requestId","ok":false""")
        assertEquals(SavedRules.Failed, refused.await())
        val silent = async { repository.rules("A") }
        advanceTimeBy(PresetRepositoryImpl.READ_LIMIT + 1.milliseconds)
        assertEquals(SavedRules.Failed, silent.await())
    }

    @Test
    fun `turning a preset's text rules on or off ends as the page says`() = test {
        coEvery { client.setPresetRules(any(), any(), any()) } answers { requestId = firstArg(); true }
        listOf(true, false).forEach { ok ->
            val change = async { repository.setRules("A", on = true) }
            result(""""ok":$ok""")
            assertEquals(ok, change.await())
        }
        coVerify(exactly = 2) { client.setPresetRules(any(), "A", true) }
    }

    @Test
    fun `after an unclear rename, a list that can't be read leaves the result unknown`() = test {
        val unreadable = async { repository.rename("A", "B") }
        result(""""ok":false,"error":"unsure"""")
        page("presetNames", ""","requestId":"$requestId","ok":false""")
        assertEquals(PresetRename.Unknown, unreadable.await())

        val silent = async { repository.rename("A", "B") }
        advanceTimeBy(PresetRepositoryImpl.RENAME_LIMIT + PresetRepositoryImpl.READ_LIMIT + 2.milliseconds)
        assertEquals(PresetRename.Unknown, silent.await())
    }
}
