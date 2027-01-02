package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import kotlinx.coroutines.flow.MutableStateFlow
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import io.mockk.coVerify
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.settings.PromptFileKind
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.FakeLastingSaves
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileRef
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReloadWait
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptRuns
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class MemoryBooksSettingsRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val reloadState = MutableStateFlow<PromptReload>(PromptReload.Idle)
    private val reloader: PromptReloader = mockk(relaxed = true) { every { state } returns reloadState }
    private val backup: PromptBackupKeeper = mockk(relaxed = true)
    private val repository = MemoryBooksSettingsRepositoryImpl(bridge, client, reloader, backup, FakeLastingSaves())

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

    private fun settingsAnswer(requestId: String, ok: Boolean = true, error: String? = null, created: Int? = null) =
        """{"v":1,"type":"memoryBooksSettings","requestId":"$requestId","ok":$ok,"checked":true,""" +
            (error?.let { """"error":"$it",""" } ?: "") + (created?.let { """"created":$it,""" } ?: "") +
            """"settings":{"keepVisible":3},"profiles":[{"index":0,"key":"k0","name":"Main","api":"current_st"}],"defaultProfile":0}"""

    /** The page answers each settings command with [answer] for its request id. */
    private fun pageAnswers(answer: (String) -> String) {
        val reply: (String) -> Boolean = { id -> bridge.onRawMessage(answer(id)); true }
        coEvery { client.requestMemoryBooksSettings(any()) } answers { reply(firstArg()) }
        coEvery { client.setMemoryBooksSetting(any(), any(), any()) } answers { reply(firstArg()) }
        coEvery { client.createMemoryBooksProfile(any(), any(), any(), any(), any()) } answers { reply(firstArg()) }
        coEvery { client.deleteMemoryBooksProfile(any(), any(), any()) } answers { reply(firstArg()) }
    }

    private fun failureOf(result: Result<*>) = (result.exceptionOrNull() as MemoryBooksException).failure

    @Test
    fun `an answer is read and kept as the latest`() = runTest {
        pageAnswers { settingsAnswer(it) }
        val setup = repository.setup().getOrThrow()
        assertEquals(3, setup.settings.keepVisible)
        assertEquals(setup, repository.latest.value)
    }

    @Test
    fun `a refused change keeps the latest as it was`() = runTest {
        pageAnswers { settingsAnswer(it, ok = false, error = "readOnly") }
        val result = repository.set(MemoryBooksSettingChange.KeepVisible(4))
        assertEquals(MemoryBooksFailure.Failed, failureOf(result))
        assertNull(repository.latest.value)
    }

    @Test
    fun `a profile that moved answers gone`() = runTest {
        pageAnswers { settingsAnswer(it, ok = false, error = "gone") }
        assertEquals(MemoryBooksFailure.Gone, failureOf(repository.deleteProfile(ProfileRef(1, "k1"))))
    }

    @Test
    fun `a new profile without its index in the answer fails`() = runTest {
        pageAnswers { settingsAnswer(it) }
        val result = repository.createProfile(ProfileRef(0, "k0"), ProfileFields(name = "New"), makeDefault = false)
        assertEquals(MemoryBooksFailure.Failed, failureOf(result))

        pageAnswers { settingsAnswer(it, created = 1) }
        assertEquals(1, repository.createProfile(ProfileRef(0, "k0"), ProfileFields(name = "New"), makeDefault = false).getOrThrow().index)
    }

    @Test
    fun `a command the lease refuses fails at once`() = runTest {
        coEvery { client.requestMemoryBooksSettings(any()) } returns false
        val started = testScheduler.currentTime
        assertTrue(repository.setup().isFailure)
        assertEquals(started, testScheduler.currentTime)
    }

    @Test
    fun `no answer fails after the timeout`() = runTest {
        coEvery { client.requestMemoryBooksSettings(any()) } returns true
        val result = async { repository.setup() }
        advanceTimeBy(9.seconds)
        runCurrent()
        assertFalse(result.isCompleted)
        advanceTimeBy(2.seconds)
        assertEquals(MemoryBooksFailure.Failed, failureOf(result.await()))
    }

    @Test
    fun `a prompts answer that isn't ok is a failure`() = runTest {
        coEvery { client.requestMemoryPrompts(any()) } answers {
            bridge.onRawMessage("""{"v":1,"type":"memoryPrompts","requestId":"${firstArg<String>()}","ok":false,"prompts":[]}""")
            true
        }
        assertTrue(repository.prompts().isFailure)
    }

    private fun answerPrompts(id: String, body: String) {
        bridge.onRawMessage("""{"v":1,"type":"memoryPrompts","requestId":"$id",$body}""")
    }

    @Test
    fun `prompts come with their text, users and whether the version allows writes`() = runTest {
        coEvery { client.requestMemoryPrompts(any()) } answers {
            answerPrompts(firstArg(), """"ok":true,"checked":false,"prompts":[{"key":"mine","name":"Mine","text":"t","usedBy":["Main"]}]""")
            true
        }
        val list = repository.prompts().getOrThrow()
        assertEquals(false, list.writable)
        assertEquals(listOf("Main"), list.prompts.single().usedBy)
    }

    @Test
    fun `reading the prompts backs up the file on the phone`() = runTest {
        coEvery { client.requestMemoryPrompts(any()) } answers {
            answerPrompts(firstArg(), """"ok":true,"checked":true,"file":{"version":1,"overrides":{}},""" +
                """"prompts":[{"key":"mine","name":"Mine","text":"t"},{"key":"summary","name":"Summary","builtin":true}]""")
            true
        }
        repository.prompts().getOrThrow()
        coVerify { backup.onFile(PromptFileKind.Summary, JsonObject(mapOf("version" to JsonPrimitive(1), "overrides" to JsonObject(emptyMap()))), setOf("summary")) }
    }

    @Test
    fun `Restore writes the phone's copy, and fails without one`() = runTest {
        val copy = JsonObject(mapOf("version" to JsonPrimitive(1)))
        coEvery { backup.stored(PromptFileKind.Summary) } returns null
        assertTrue(repository.restorePrompts().isFailure)
        coEvery { backup.stored(PromptFileKind.Summary) } returns copy
        coEvery { client.restoreMemoryPrompts(any(), any()) } answers {
            answerPrompts(firstArg(), """"ok":true,"checked":true,"written":true,"prompts":[]""")
            true
        }
        assertTrue(repository.restorePrompts().isSuccess)
        coVerify { client.restoreMemoryPrompts(any(), copy) }
        coVerify { reloader.request() }
    }

    @Test
    fun `a read waits while the page is about to reload after a prompt was saved`() = runTest {
        reloadState.value = PromptReload.Pending
        coEvery { client.requestMemoryPrompts(any()) } answers {
            answerPrompts(firstArg(), """"ok":true,"checked":true,"prompts":[]""")
            true
        }
        val read = async { repository.prompts() }
        runCurrent()
        coVerify(exactly = 0) { client.requestMemoryPrompts(any()) }
        reloadState.value = PromptReload.Idle
        assertTrue(read.await().isSuccess)
    }

    @Test
    fun `each error the page reports for a prompt has its own failure`() = runTest {
        for ((error, failure) in listOf("unreadable" to MemoryBooksFailure.Unreadable, "gone" to MemoryBooksFailure.Gone, "unchecked" to MemoryBooksFailure.Failed)) {
            coEvery { client.saveMemoryPrompt(any(), "mine", "N", "T") } answers {
                answerPrompts(firstArg(), """"ok":false,"error":"$error"""")
                true
            }
            assertEquals(failure, failureOf(repository.savePrompt("mine", "N", "T")))
        }
    }

    @Test
    fun `a copy answers the new key, and one without a key fails`() = runTest {
        coEvery { client.copyMemoryPrompt(any(), "mine", "") } answers {
            answerPrompts(firstArg(), """"ok":true,"checked":true,"written":true,"created":"mine-copy","prompts":[]""")
            true
        }
        assertEquals("mine-copy", repository.copyPrompt("mine").getOrThrow().key)
        coEvery { client.copyMemoryPrompt(any(), "mine", "") } answers {
            answerPrompts(firstArg(), """"ok":true,"checked":true,"written":true,"prompts":[]""")
            true
        }
        assertEquals(MemoryBooksFailure.Failed, failureOf(repository.copyPrompt("mine")))
    }

    @Test
    fun `a prompt write waits longer than a read for its answer`() = runTest {
        coEvery { client.deleteMemoryPrompt(any(), "mine") } returns true
        val result = async { repository.deletePrompt("mine") }
        advanceTimeBy(19.seconds)
        runCurrent()
        assertFalse(result.isCompleted)
        advanceTimeBy(2.seconds)
        assertEquals(MemoryBooksFailure.Failed, failureOf(result.await()))
    }

    @Test
    fun `a written prompt and a write without an answer ask for the reload, a read or a refused write doesn't`() = runTest {
        coEvery { client.requestMemoryPrompts(any()) } answers {
            answerPrompts(firstArg(), """"ok":true,"checked":true,"prompts":[]""")
            true
        }
        repository.prompts()
        coEvery { client.saveMemoryPrompt(any(), "mine", "N", "T") } answers {
            answerPrompts(firstArg(), """"ok":false,"error":"unreadable"""")
            true
        }
        repository.savePrompt("mine", "N", "T")
        verify(exactly = 0) { reloader.request() }

        coEvery { client.saveMemoryPrompt(any(), "mine", "N", "T") } answers {
            answerPrompts(firstArg(), """"ok":true,"checked":true,"written":true,"prompts":[]""")
            true
        }
        repository.savePrompt("mine", "N", "T")
        verify(exactly = 1) { reloader.request() }

        coEvery { client.deleteMemoryPrompt(any(), "mine") } returns true
        val noAnswer = async { repository.deletePrompt("mine") }
        advanceTimeBy(21.seconds)
        noAnswer.await()
        verify(exactly = 2) { reloader.request() }

        coEvery { client.deleteMemoryPrompt(any(), "mine") } returns false
        repository.deletePrompt("mine")
        verify(exactly = 2) { reloader.request() }
    }

    private fun answerSide(id: String, body: String) {
        bridge.onRawMessage("""{"v":1,"type":"sidePrompts","requestId":"$id",$body}""")
    }

    private val assessJson =
        """{"key":"assess","name":"Assess","enabled":true,"prompt":"P","responseFormat":"F","builtin":true,""" +
            """"runs":{"afterMemory":true,"interval":null,"manual":true}}"""

    @Test
    fun `side prompts come with when they run, sets, and their file goes to the side copy`() = runTest {
        coEvery { client.requestSidePrompts(any()) } answers {
            answerSide(
                firstArg(),
                """"ok":true,"checked":true,"hasSets":true,"file":{"version":2},"prompts":[$assessJson,""" +
                    """{"key":"weather","name":"Weather","runs":{"interval":25}},{"key":"clip-review","name":"MA","special":true,"builtin":true}]"""
            )
            true
        }
        val list = repository.sidePrompts().getOrThrow()
        assertTrue(list.writable && list.hasSets)
        val assess = list.prompts[0]
        assertEquals(SidePromptRuns(afterMemory = true, byHand = true), assess.runs)
        assertTrue(assess.canSwitch && assess.builtin)
        assertEquals(SidePromptRuns(everyMessages = 25), list.prompts[1].runs)
        assertTrue(list.prompts[2].assistance)
        assertFalse(list.prompts[2].canSwitch)
        assertEquals(list, repository.latestSidePrompts.value)
        coVerify { backup.onFile(PromptFileKind.Side, JsonObject(mapOf("version" to JsonPrimitive(2))), setOf("assess", "clip-review"), null, false) }
    }

    @Test
    fun `a side prompt save sends what the editor opened with, and a written save asks for the reload`() = runTest {
        val loaded = SidePrompt("assess", "Assess", enabled = true, prompt = "P", responseFormat = "F")
        coEvery { client.saveSidePrompt(any(), "assess", "N", "T", "R", "Assess", "P", "F") } answers {
            answerSide(firstArg(), """"ok":true,"checked":true,"written":true,"prompts":[$assessJson]""")
            true
        }
        assertTrue(repository.saveSidePrompt("assess", "N", "T", "R", loaded).isSuccess)
        verify(exactly = 1) { reloader.request() }
    }

    @Test
    fun `a refused side prompt save carries the macros`() = runTest {
        for ((error, failure) in listOf("macro" to MemoryBooksFailure.Macro, "keywordMacro" to MemoryBooksFailure.KeywordMacro)) {
            coEvery { client.saveSidePrompt(any(), "assess", "N", "T", "R", null, null, null) } answers {
                answerSide(firstArg(), """"ok":false,"error":"$error","macros":["{{topic}}"]""")
                true
            }
            val error = repository.saveSidePrompt("assess", "N", "T", "R").exceptionOrNull() as MemoryBooksException
            assertEquals(failure, error.failure)
            assertEquals(listOf("{{topic}}"), error.macros)
        }
        verify(exactly = 0) { reloader.request() }
    }

    @Test
    fun `a switch uses Memory Books' command only while no reload waits, and the command needs no reload`() = runTest {
        coEvery { client.setSidePromptEnabled(any(), "assess", false, any()) } answers {
            answerSide(firstArg(), """"ok":true,"checked":true,"written":${!arg<Boolean>(3)},"prompts":[$assessJson]""")
            true
        }
        assertTrue(repository.setSidePromptEnabled("assess", false).isSuccess)
        coVerify { client.setSidePromptEnabled(any(), "assess", false, true) }
        verify(exactly = 0) { reloader.request() }

        reloadState.value = PromptReload.Waiting(PromptReloadWait.Reply)
        assertTrue(repository.setSidePromptEnabled("assess", false).isSuccess)
        coVerify { client.setSidePromptEnabled(any(), "assess", false, false) }
        verify(exactly = 1) { reloader.request() }
    }

    @Test
    fun `restoring the side prompts writes the phone's copy back, and fails without a copy`() = runTest {
        val copy = JsonObject(mapOf("version" to JsonPrimitive(2)))
        coEvery { backup.stored(PromptFileKind.Side) } returns null
        assertTrue(repository.restoreSidePrompts().isFailure)
        coEvery { backup.stored(PromptFileKind.Side) } returns copy
        coEvery { client.restoreSidePrompts(any(), any()) } answers {
            answerSide(firstArg(), """"ok":true,"checked":true,"written":true,"file":{"version":2},"prompts":[]""")
            true
        }
        assertTrue(repository.restoreSidePrompts().isSuccess)
        coVerify { client.restoreSidePrompts(any(), copy) }
        coVerify { backup.onFile(PromptFileKind.Side, copy, emptySet(), null, true) }
    }

    @Test
    fun `a summary minimum is saved under Memory Books' number for the kind`() = runTest {
        coEvery { client.setSummaryMinimum(any(), 2, 3) } answers {
            bridge.onRawMessage(settingsAnswer(firstArg()))
            true
        }
        assertTrue(repository.setSummaryMinimum(SummaryKind.Chapter, 3).isSuccess)
        coVerify(exactly = 1) { client.setSummaryMinimum(any(), 2, 3) }
    }

    @Test
    fun `saving, making default and deleting a profile name the right one`() = runTest {
        pageAnswers { settingsAnswer(it) }
        coEvery { client.saveMemoryBooksProfile(any(), any(), any(), any(), any()) } answers { bridge.onRawMessage(settingsAnswer(firstArg())); true }
        coEvery { client.setDefaultMemoryBooksProfile(any(), any(), any()) } answers { bridge.onRawMessage(settingsAnswer(firstArg())); true }
        val profile = ProfileRef(2, "k2")

        assertTrue(repository.saveProfile(profile, ProfileFields(name = "Mine"), makeDefault = true).isSuccess)
        assertTrue(repository.makeDefault(profile).isSuccess)
        assertTrue(repository.deleteProfile(profile).isSuccess)

        coVerify(exactly = 1) { client.saveMemoryBooksProfile(any(), 2, "k2", JsonObject(mapOf("name" to JsonPrimitive("Mine"))), true) }
        coVerify(exactly = 1) { client.setDefaultMemoryBooksProfile(any(), 2, "k2") }
        coVerify(exactly = 1) { client.deleteMemoryBooksProfile(any(), 2, "k2") }
    }

    @Test
    fun `deleting a prompt that was written reloads the page`() = runTest {
        coEvery { client.deleteMemoryPrompt(any(), "mine") } answers {
            bridge.onRawMessage("""{"v":1,"type":"memoryPrompts","requestId":"${firstArg<String>()}","ok":true,"written":true,"prompts":[]}""")
            true
        }

        assertEquals(emptyList<MemoryPrompt>(), repository.deletePrompt("mine").getOrThrow().prompts)
        verify(exactly = 1) { reloader.request() }
    }

    @Test
    fun `dismissing a reset notice affects only its own prompt file`() = runTest {
        repository.dismissPromptReset()
        coVerify(exactly = 1) { backup.dismiss(PromptFileKind.Summary) }
        coVerify(exactly = 0) { backup.dismiss(PromptFileKind.Side) }

        repository.dismissSidePromptReset()
        coVerify(exactly = 1) { backup.dismiss(PromptFileKind.Side) }
    }

    @Test
    fun `a save whose screen is left still gets its reload, and one that waits for a reload still goes out`() = runTest {
        val lasting = MemoryBooksSettingsRepositoryImpl(bridge, client, reloader, backup, LastingSavesImpl(backgroundScope))
        var saveId = ""
        coEvery { client.saveMemoryPrompt(any(), "mine", "N", "T") } answers { saveId = firstArg(); true }
        coEvery { client.saveMemoryBooksProfile(any(), any(), any(), any(), any()) } returns true

        val save = launch { lasting.savePrompt("mine", "N", "T") }
        runCurrent()
        save.cancel()
        answerPrompts(saveId, """"ok":true,"checked":true,"written":true,"prompts":[]""")
        runCurrent()
        verify(exactly = 1) { reloader.request() }

        reloadState.value = PromptReload.Pending
        val use = launch { lasting.saveProfile(ProfileRef(0, "k0"), ProfileFields(prompt = "mine"), makeDefault = false) }
        runCurrent()
        use.cancel()
        reloadState.value = PromptReload.Idle
        runCurrent()
        coVerify(exactly = 1) { client.saveMemoryBooksProfile(any(), 0, "k0", any(), false) }
    }
}
