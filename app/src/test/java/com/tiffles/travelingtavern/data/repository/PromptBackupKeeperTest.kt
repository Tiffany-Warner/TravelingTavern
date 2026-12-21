package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.settings.PromptBackups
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
    private class FakeBackups : PromptBackups {
        val copies = mutableMapOf<String, StoredPrompts>()
        override suspend fun read(server: String) = copies[server]
        override suspend fun write(server: String, prompts: StoredPrompts) { copies[server] = prompts }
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
        keeper.onFile(edited, builtins)
        assertEquals(StoredPrompts(edited, now), backups.copies["http://192.0.2.1:8000"])
        assertNull(keeper.reset.value)
    }

    @Test
    fun `a reset raises the notice and keeps the copy`() = runTest {
        val taken = Instant.parse("2026-12-19T09:00:00Z")
        backups.copies["http://192.0.2.1:8000"] = StoredPrompts(edited, taken)
        keeper.onFile(wiped, builtins)
        assertEquals(PromptResetNotice(taken), keeper.reset.value)
        assertEquals(edited, backups.copies["http://192.0.2.1:8000"]?.file)
        assertEquals(edited, keeper.stored())
    }

    @Test
    fun `Dismiss keeps the reset file as the copy`() = runTest {
        backups.copies["http://192.0.2.1:8000"] = StoredPrompts(edited, Instant.parse("2026-12-19T09:00:00Z"))
        keeper.onFile(wiped, builtins)
        keeper.dismiss()
        assertNull(keeper.reset.value)
        assertEquals(StoredPrompts(wiped, now), backups.copies["http://192.0.2.1:8000"])
    }

    @Test
    fun `each server has its own copy`() = runTest {
        keeper.onFile(edited, builtins)
        server.value = ServerConfig("http://192.0.2.2:8000", null, false)
        keeper.onFile(wiped, builtins)
        assertNull(keeper.reset.value)
        assertEquals(edited, backups.copies["http://192.0.2.1:8000"]?.file)
        assertEquals(wiped, backups.copies["http://192.0.2.2:8000"]?.file)
    }
}
