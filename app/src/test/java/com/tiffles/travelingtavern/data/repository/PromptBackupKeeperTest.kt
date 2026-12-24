package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.settings.PromptBackups
import com.tiffles.travelingtavern.data.settings.PromptFileKind
import com.tiffles.travelingtavern.data.settings.StoredPrompts
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class PromptBackupKeeperTest {
    /** The summary prompts' copies in [copies], the side prompts' in [sideCopies], by server. */
    private class FakeBackups : PromptBackups {
        val copies = mutableMapOf<String, StoredPrompts>()
        val sideCopies = mutableMapOf<String, StoredPrompts>()
        private fun of(kind: PromptFileKind) = if (kind == PromptFileKind.Summary) copies else sideCopies
        override suspend fun read(server: String, kind: PromptFileKind) = of(kind)[server]
        override suspend fun write(server: String, kind: PromptFileKind, prompts: StoredPrompts) { of(kind)[server] = prompts }
    }

    private val server = MutableStateFlow<ServerConfig?>(ServerConfig("http://192.0.2.1:8000", null, false))
    private val servers: ServerConfigRepository = mockk { every { observe() } returns server }
    private val backups = FakeBackups()
    private val now = Instant.parse("2026-12-20T16:00:00Z")
    private val keeper = PromptBackupKeeper(backups, servers, Clock.fixed(now, ZoneOffset.UTC))
    private val builtins = setOf("summary")

    private fun file(json: String): JsonObject = Json.parseToJsonElement(json).jsonObject

    private val edited = file(
        """{"version":1,"overrides":{"summary":{"prompt":"S","createdAt":"2026-12-01T10:00:00Z"},""" +
            """"mine":{"prompt":"M","createdAt":"2026-12-05T10:00:00Z"}}}"""
    )
    private val wiped = file("""{"version":1,"overrides":{"summary":{"prompt":"S","createdAt":"2026-12-20T15:00:00Z"}}}""")

    @Test
    fun `the first read becomes the copy`() = runTest {
        keeper.onFile(PromptFileKind.Summary, edited, builtins)
        assertEquals(StoredPrompts(edited, now), backups.copies["http://192.0.2.1:8000"])
        assertNull(keeper.reset(PromptFileKind.Summary).value)
    }

    @Test
    fun `a reset raises the notice and keeps the copy`() = runTest {
        val taken = Instant.parse("2026-12-19T09:00:00Z")
        backups.copies["http://192.0.2.1:8000"] = StoredPrompts(edited, taken)
        keeper.onFile(PromptFileKind.Summary, wiped, builtins)
        assertEquals(PromptResetNotice(taken), keeper.reset(PromptFileKind.Summary).value)
        assertEquals(edited, backups.copies["http://192.0.2.1:8000"]?.file)
        assertEquals(edited, keeper.stored(PromptFileKind.Summary))
    }

    @Test
    fun `Dismiss keeps the reset file as the copy`() = runTest {
        backups.copies["http://192.0.2.1:8000"] = StoredPrompts(edited, Instant.parse("2026-12-19T09:00:00Z"))
        keeper.onFile(PromptFileKind.Summary, wiped, builtins)
        keeper.dismiss(PromptFileKind.Summary)
        assertNull(keeper.reset(PromptFileKind.Summary).value)
        assertEquals(StoredPrompts(wiped, now), backups.copies["http://192.0.2.1:8000"])
    }

    @Test
    fun `each server has its own copy`() = runTest {
        keeper.onFile(PromptFileKind.Summary, edited, builtins)
        server.value = ServerConfig("http://192.0.2.2:8000", null, false)
        keeper.onFile(PromptFileKind.Summary, wiped, builtins)
        assertNull(keeper.reset(PromptFileKind.Summary).value)
        assertEquals(edited, backups.copies["http://192.0.2.1:8000"]?.file)
        assertEquals(wiped, backups.copies["http://192.0.2.2:8000"]?.file)
    }

    @Test
    fun `a write after a reset keeps the copy`() = runTest {
        val taken = Instant.parse("2026-12-19T09:00:00Z")
        backups.copies["http://192.0.2.1:8000"] = StoredPrompts(edited, taken)
        keeper.onFile(PromptFileKind.Summary, wiped, builtins)
        val afterEdit = file("""{"version":1,"overrides":{"summary":{"prompt":"S2","createdAt":"2026-12-20T15:00:00Z","updatedAt":"2026-12-20T15:05:00Z"}}}""")
        keeper.onFile(PromptFileKind.Summary, afterEdit, builtins, before = wiped)
        assertEquals(PromptResetNotice(taken), keeper.reset(PromptFileKind.Summary).value)
        assertEquals(edited, backups.copies["http://192.0.2.1:8000"]?.file)
    }

    @Test
    fun `an edit made on a reset file the app hadn't read yet raises the notice`() = runTest {
        backups.copies["http://192.0.2.1:8000"] = StoredPrompts(edited, Instant.parse("2026-12-19T09:00:00Z"))
        val afterEdit = file("""{"version":1,"overrides":{"summary":{"prompt":"S2","createdAt":"2026-12-20T15:00:00Z","updatedAt":"2026-12-20T15:05:00Z"}}}""")
        keeper.onFile(PromptFileKind.Summary, afterEdit, builtins, before = wiped)
        assertEquals(edited, backups.copies["http://192.0.2.1:8000"]?.file)
        assertEquals(PromptResetNotice(Instant.parse("2026-12-19T09:00:00Z")), keeper.reset(PromptFileKind.Summary).value)
    }

    @Test
    fun `the Restore answer becomes the copy and ends the notice`() = runTest {
        backups.copies["http://192.0.2.1:8000"] = StoredPrompts(edited, Instant.parse("2026-12-19T09:00:00Z"))
        keeper.onFile(PromptFileKind.Summary, wiped, builtins)
        keeper.onFile(PromptFileKind.Summary, edited, builtins, before = wiped, restored = true)
        assertNull(keeper.reset(PromptFileKind.Summary).value)
        assertEquals(StoredPrompts(edited, now), backups.copies["http://192.0.2.1:8000"])
    }

    @Test
    fun `a plain read after a write on a reset file keeps the copy and the notice, also after a restart`() = runTest {
        val taken = Instant.parse("2026-12-19T09:00:00Z")
        backups.copies["http://192.0.2.1:8000"] = StoredPrompts(edited, taken)
        keeper.onFile(PromptFileKind.Summary, wiped, builtins)
        val afterEdit = file("""{"version":1,"overrides":{"summary":{"prompt":"S2","createdAt":"2026-12-20T15:00:00Z","updatedAt":"2026-12-20T15:05:00Z"}}}""")
        keeper.onFile(PromptFileKind.Summary, afterEdit, builtins, before = wiped)
        keeper.onFile(PromptFileKind.Summary, afterEdit, builtins)
        assertEquals(PromptResetNotice(taken), keeper.reset(PromptFileKind.Summary).value)
        assertEquals(edited, backups.copies["http://192.0.2.1:8000"]?.file)

        val restarted = PromptBackupKeeper(backups, servers, Clock.fixed(now, ZoneOffset.UTC))
        restarted.onFile(PromptFileKind.Summary, afterEdit, builtins)
        assertEquals(PromptResetNotice(taken), restarted.reset(PromptFileKind.Summary).value)
        assertEquals(edited, restarted.stored(PromptFileKind.Summary))
        restarted.dismiss(PromptFileKind.Summary)
        assertNull(restarted.reset(PromptFileKind.Summary).value)
        assertEquals(StoredPrompts(afterEdit, now), backups.copies["http://192.0.2.1:8000"])
    }

    @Test
    fun `the side prompt file has its own copy and reset`() = runTest {
        val side = file(
            """{"version":2,"prompts":{"assess":{"key":"assess","name":"A","enabled":true,"prompt":"P","createdAt":"2026-11-01T00:00:00Z",""" +
                """"updatedAt":"2026-12-01T00:00:00Z"},"notes":{"key":"notes","name":"N","enabled":false,"prompt":"P",""" +
                """"createdAt":"2026-12-02T00:00:00Z","updatedAt":"2026-12-02T00:00:00Z"}},"sets":{}}"""
        )
        val sideReset = file(
            """{"version":2,"prompts":{"assess":{"key":"assess","name":"A","enabled":false,"prompt":"P",""" +
                """"createdAt":"2026-12-20T15:00:00Z","updatedAt":"2026-12-20T15:00:00Z"}},"sets":{}}"""
        )
        keeper.onFile(PromptFileKind.Summary, edited, builtins)
        keeper.onFile(PromptFileKind.Side, side, setOf("assess"))
        assertEquals(side, backups.sideCopies["http://192.0.2.1:8000"]?.file)
        assertEquals(edited, backups.copies["http://192.0.2.1:8000"]?.file)

        keeper.onFile(PromptFileKind.Side, sideReset, setOf("assess"))
        assertEquals(PromptResetNotice(now), keeper.reset(PromptFileKind.Side).value)
        assertNull(keeper.reset(PromptFileKind.Summary).value)
        assertEquals(side, keeper.stored(PromptFileKind.Side))

        keeper.dismiss(PromptFileKind.Side)
        assertNull(keeper.reset(PromptFileKind.Side).value)
        assertEquals(sideReset, backups.sideCopies["http://192.0.2.1:8000"]?.file)
        assertEquals(edited, backups.copies["http://192.0.2.1:8000"]?.file)
    }
}
