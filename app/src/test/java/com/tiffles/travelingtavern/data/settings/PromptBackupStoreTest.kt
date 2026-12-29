package com.tiffles.travelingtavern.data.settings

import android.content.Context
import android.util.Log
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant

/** The phone's copies of Memory Books' prompt files: the only way back after Memory Books has reset one. */
class PromptBackupStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = mockk { every { filesDir } answers { folder.root } }
    private val store = PromptBackupStore(context)

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    private fun prompts(text: String, resetOpen: Boolean = false) =
        StoredPrompts(JsonObject(mapOf("prompt" to JsonPrimitive(text))), Instant.ofEpochMilli(1_796_000_000_123), resetOpen)

    private fun files(): List<File> = folder.root.walk().filter { it.isFile }.toList()

    @Test
    fun `a copy is read back as it was written, also after a restart`() = runTest {
        assertNull(store.read(SERVER, PromptFileKind.Summary))
        store.write(SERVER, PromptFileKind.Summary, prompts("old"))
        store.write(SERVER, PromptFileKind.Summary, prompts("mine", resetOpen = true))

        assertEquals(prompts("mine", resetOpen = true), PromptBackupStore(context).read(SERVER, PromptFileKind.Summary))
        assertEquals("no half-written file stays", 1, files().size)
    }

    @Test
    fun `each server and each prompt file has its own copy, without the address in its name`() = runTest {
        store.write(SERVER, PromptFileKind.Summary, prompts("summary"))
        store.write(SERVER, PromptFileKind.Side, prompts("side"))
        store.write(OTHER, PromptFileKind.Summary, prompts("other"))

        assertEquals(prompts("summary"), store.read(SERVER, PromptFileKind.Summary))
        assertEquals(prompts("side"), store.read(SERVER, PromptFileKind.Side))
        assertEquals(prompts("other"), store.read(OTHER, PromptFileKind.Summary))
        assertNull(store.read(OTHER, PromptFileKind.Side))
        files().forEach { assertFalse(it.name.contains("192.0.2")) }
    }

    @Test
    fun `a damaged copy counts as none`() = runTest {
        store.write(SERVER, PromptFileKind.Summary, prompts("mine"))
        files().single().writeText("""{"takenAt":17""")

        assertNull(store.read(SERVER, PromptFileKind.Summary))
    }

    private companion object {
        const val SERVER = "http://192.0.2.1:8000"
        const val OTHER = "http://192.0.2.2:8000"
    }
}
