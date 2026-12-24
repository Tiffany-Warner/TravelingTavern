package com.tiffles.travelingtavern.data.repository

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptResetCheckTest {
    private val builtins = setOf("summary", "minimal")

    private fun entry(name: String, text: String, created: String, updated: String? = null) =
        """"displayName":"$name","prompt":"$text","createdAt":"$created"""" + (updated?.let { ""","updatedAt":"$it"""" } ?: "")

    private fun file(vararg entries: Pair<String, String>): JsonObject =
        Json.parseToJsonElement(
            """{"version":1,"overrides":{""" + entries.joinToString(",") { (k, v) -> """"$k":{$v}""" } + "}}"
        ).jsonObject

    private val old = "2026-12-01T10:00:00.000Z"
    private val reset = "2026-12-20T15:00:00.100Z"
    private val resetLater = "2026-12-20T15:00:00.700Z"

    /** The phone's copy: a custom prompt, an edited built-in and an untouched one. */
    private val stored = file(
        "my-prompt" to entry("Mine", "My text", "2026-12-05T09:00:00.000Z"),
        "summary" to entry("Summary", "Edited text", old, updated = "2026-12-06T09:00:00.000Z"),
        "minimal" to entry("Minimal", "Original minimal", old)
    )

    @Test
    fun `a reset that lost a custom prompt is a reset`() {
        val file = file(
            "summary" to entry("Summary", "Edited text", reset),
            "minimal" to entry("Minimal", "Original minimal", resetLater)
        )
        assertTrue(PromptResetCheck.isReset(file, stored, builtins))
    }

    @Test
    fun `a reset that only lost an edited built-in is a reset`() {
        val storedNoCustom = file(
            "summary" to entry("Summary", "Edited text", old, updated = "2026-12-06T09:00:00.000Z"),
            "minimal" to entry("Minimal", "Original minimal", old)
        )
        val file = file(
            "summary" to entry("Summary", "Original summary", reset),
            "minimal" to entry("Minimal", "Original minimal", resetLater)
        )
        assertTrue(PromptResetCheck.isReset(file, storedNoCustom, builtins))
    }

    @Test
    fun `a prompt deleted on the desktop is not a reset`() {
        val file = file(
            "summary" to entry("Summary", "Edited text", old, updated = "2026-12-06T09:00:00.000Z"),
            "minimal" to entry("Minimal", "Original minimal", old)
        )
        assertFalse(PromptResetCheck.isReset(file, stored, builtins))
    }

    @Test
    fun `a never-edited file put back from a backup over a newer copy is not a reset, though it lost a custom prompt`() {
        val older = "2026-11-21T00:51:18.950Z"
        val backup = file(
            "summary" to entry("Summary", "Original summary", older),
            "minimal" to entry("Minimal", "Original minimal", older)
        )
        assertFalse(PromptResetCheck.isReset(backup, stored, builtins))
    }

    @Test
    fun `a desktop delete in a file never edited is not a reset`() {
        val untouched = file(
            "my-prompt" to entry("Mine", "My text", "2026-12-05T09:00:00.000Z"),
            "summary" to entry("Summary", "Original summary", old),
            "minimal" to entry("Minimal", "Original minimal", old)
        )
        val file = file(
            "summary" to entry("Summary", "Original summary", old),
            "minimal" to entry("Minimal", "Original minimal", old)
        )
        assertFalse(PromptResetCheck.isReset(file, untouched, builtins))
    }

    @Test
    fun `the app's own Reset to original is not a reset`() {
        // The app's write leaves the file without the built-in's entry, and the copy is updated with it.
        val after = file(
            "summary" to entry("Summary", "Original summary", old),
            "my-prompt" to entry("Mine", "My text", "2026-12-05T09:00:00.000Z")
        )
        assertFalse(PromptResetCheck.isReset(after, after, builtins))
    }

    @Test
    fun `an empty copy finds no reset`() {
        val file = file(
            "summary" to entry("Summary", "Original summary", reset),
            "minimal" to entry("Minimal", "Original minimal", resetLater)
        )
        assertFalse(PromptResetCheck.isReset(file, file(), builtins))
    }

    @Test
    fun `times more than a second apart are not a reset`() {
        val file = file(
            "summary" to entry("Summary", "Original summary", reset),
            "minimal" to entry("Minimal", "Original minimal", "2026-12-20T15:00:02.000Z")
        )
        assertFalse(PromptResetCheck.isReset(file, stored, builtins))
    }
}
