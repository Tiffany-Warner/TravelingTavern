package com.tiffles.travelingtavern.data.repository

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Duration
import java.time.Instant

/**
 * Tells whether Memory Books reset its prompt file: it rewrites the whole file with its built-ins
 * when it can't read the file, so every entry then has the same `createdAt` (within a second), none
 * has an `updatedAt`, and that time is the moment of the reset: later than every time in the phone's
 * copy, which was taken before. A reset counts only when it lost something the phone's copy has: a
 * custom prompt is missing, or a built-in's text or name differs.
 *
 * The later time tells a reset from a prompt deleted on the desktop and from a file never edited
 * (also matching times and no `updatedAt`, but old ones, also when such a file is put back from a
 * backup).
 */
internal object PromptResetCheck {
    private const val OVERRIDES = "overrides"
    private const val CREATED = "createdAt"
    private const val UPDATED = "updatedAt"
    private const val TEXT = "prompt"
    private const val NAME = "displayName"
    private val SAME_TIME: Duration = Duration.ofSeconds(1)

    /** True when [file] looks like Memory Books' reset and lost something [stored] has. */
    fun isReset(file: JsonObject, stored: JsonObject, builtinKeys: Set<String>): Boolean {
        val entries = file.entries() ?: return false
        val old = stored.entries() ?: return false
        if (entries.isEmpty()) return false
        val rewrittenAt = rewrittenAtOnce(entries) ?: return false
        val newestKept = old.values.flatMap { listOfNotNull(created(it), time(it, UPDATED)) }.maxOrNull()
        if (newestKept != null && rewrittenAt <= newestKept) return false
        val customLost = old.keys.any { it !in builtinKeys && it !in entries }
        val builtinChanged = old.any { (key, entry) ->
            key in builtinKeys && entries[key]?.let { text(it) != text(entry) || name(it) != name(entry) } ?: false
        }
        return customLost || builtinChanged
    }

    /** The earliest of the entries' shared `createdAt` when all were written at once, else null. */
    private fun rewrittenAtOnce(entries: Map<String, JsonObject>): Instant? {
        if (entries.values.any { it.containsKey(UPDATED) }) return null
        val times = entries.values.map { created(it) ?: return null }
        return times.min().takeIf { Duration.between(it, times.max()) <= SAME_TIME }
    }

    private fun JsonObject.entries(): Map<String, JsonObject>? {
        val overrides = this[OVERRIDES] as? JsonObject ?: return null
        return overrides.mapValues { (_, value) -> value as? JsonObject ?: return null }
    }

    private fun created(entry: JsonObject): Instant? = time(entry, CREATED)

    private fun time(entry: JsonObject, field: String): Instant? =
        string(entry, field)?.let { runCatching { Instant.parse(it) }.getOrNull() }

    private fun text(entry: JsonObject): String? = string(entry, TEXT)

    private fun name(entry: JsonObject): String? = string(entry, NAME)

    private fun string(entry: JsonObject, field: String): String? =
        (entry[field] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
