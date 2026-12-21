package com.tiffles.travelingtavern.data.repository

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SidePromptResetCheckTest {
    private val builtins = setOf("plotpoints", "assess", "clip-review")

    private fun prompt(key: String, created: String, updated: String = created, text: String = "Text of $key", enabled: Boolean = false) =
        """"$key":{"key":"$key","name":"$key","enabled":$enabled,"prompt":"$text","responseFormat":"F","createdAt":"$created","updatedAt":"$updated"}"""

    private fun file(vararg prompts: String, sets: String = "{}"): JsonObject =
        Json.parseToJsonElement("""{"version":2,"prompts":{${prompts.joinToString(",")}},"sets":$sets}""").jsonObject

    private val old = "2026-11-21T00:51:18.950Z"
    private val now = "2026-12-20T15:00:00.000Z"
    private val set = """{"evening":{"key":"evening","name":"Evening","items":[]}}"""

    /** The phone's copy: built-ins never edited, a custom prompt, an edited built-in and a set. */
    private val copy = file(
        prompt("plotpoints", old),
        prompt("assess", old, updated = "2026-12-01T10:00:00.000Z", text = "My assess", enabled = true),
        prompt("clip-review", old),
        prompt("notes", "2026-12-05T10:00:00.000Z"),
        sets = set
    )

    /** What Memory Books writes on a reset: its built-ins, one new time, no sets. */
    private val reset = file(prompt("plotpoints", now), prompt("assess", now), prompt("clip-review", now))

    @Test
    fun `a reset that lost a custom prompt, an edited built-in and the sets is a reset`() {
        assertTrue(SidePromptResetCheck.isReset(reset, copy, builtins))
    }

    @Test
    fun `a reset that lost only a set is a reset`() {
        val onlySet = file(prompt("plotpoints", old), prompt("assess", old), sets = set)
        assertTrue(SidePromptResetCheck.isReset(file(prompt("plotpoints", now), prompt("assess", now)), onlySet, builtins))
    }

    @Test
    fun `a reset that lost only an edited built-in's on state is a reset`() {
        val edited = file(prompt("plotpoints", old), prompt("assess", old, enabled = true))
        assertTrue(SidePromptResetCheck.isReset(file(prompt("plotpoints", now), prompt("assess", now)), edited, builtins))
    }

    @Test
    fun `a file never edited is not a reset, though its prompts share one time with updatedAt equal to it`() {
        val neverEdited = file(prompt("plotpoints", old), prompt("assess", old), prompt("clip-review", old))
        assertFalse(SidePromptResetCheck.isReset(neverEdited, neverEdited, builtins))
    }

    @Test
    fun `a never-edited file put back over a copy with newer times is not a reset, though it lost an edit`() {
        val neverEdited = file(prompt("plotpoints", old), prompt("assess", old), prompt("clip-review", old))
        assertFalse(SidePromptResetCheck.isReset(neverEdited, copy, builtins))
    }

    @Test
    fun `a reset at the same moment as the copy's newest time is not new`() {
        val atCopyTime = file(prompt("plotpoints", "2026-12-05T10:00:00.000Z"), prompt("assess", "2026-12-05T10:00:00.000Z"))
        assertFalse(SidePromptResetCheck.isReset(atCopyTime, copy, builtins))
    }

    @Test
    fun `a prompt or a set deleted on the desktop is not a reset`() {
        val deleted = file(prompt("plotpoints", old), prompt("assess", old, updated = "2026-12-01T10:00:00.000Z", text = "My assess", enabled = true),
            prompt("clip-review", old))
        assertFalse(SidePromptResetCheck.isReset(deleted, copy, builtins))
    }

    @Test
    fun `a rewrite that lost nothing the copy has is not a reset`() {
        val plain = file(prompt("plotpoints", old), prompt("assess", old), prompt("clip-review", old))
        assertFalse(SidePromptResetCheck.isReset(reset, plain, builtins))
    }

    @Test
    fun `prompts with different times, or one saved later, are not a rewrite`() {
        assertFalse(SidePromptResetCheck.isReset(file(prompt("plotpoints", now), prompt("assess", "2026-12-20T15:00:05.000Z")), copy, builtins))
        assertFalse(SidePromptResetCheck.isReset(file(prompt("plotpoints", now), prompt("assess", now, updated = "2026-12-20T16:00:00.000Z")), copy, builtins))
    }

    @Test
    fun `times within a second count as one rewrite`() {
        assertTrue(SidePromptResetCheck.isReset(file(prompt("plotpoints", now), prompt("assess", "2026-12-20T15:00:00.900Z")), copy, builtins))
    }

    @Test
    fun `a file that isn't the expected shape is never a reset`() {
        assertFalse(SidePromptResetCheck.isReset(Json.parseToJsonElement("""{"version":2,"prompts":[]}""").jsonObject, copy, builtins))
        assertFalse(SidePromptResetCheck.isReset(file(), copy, builtins))
    }
}
