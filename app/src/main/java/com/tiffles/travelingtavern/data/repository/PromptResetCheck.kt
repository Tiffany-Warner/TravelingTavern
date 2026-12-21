package com.tiffles.travelingtavern.data.repository

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Duration
import java.time.Instant

/**
 * Tells whether Memory Books reset its prompt file: it rewrites the whole file with its built-ins
 * when it can't read the file, so every entry then has the same `createdAt` (within a second), none
 * has an `updatedAt`, and those times are new. A reset counts only when it lost something the
 * phone's copy has: a custom prompt is missing, or a built-in's text or name differs.
 *
 * The new times tell a reset from a prompt deleted on the desktop: a file never edited also has
 * matching times and no `updatedAt`, but its built-ins keep the times of the phone's copy.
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
        if (entries.isEmpty() || !rewrittenAtOnce(entries)) return false
        val rewritten = entries.any { (key, entry) -> old[key]?.let { created(it) != created(entry) } ?: false }
        if (!rewritten) return false
        val customLost = old.keys.any { it !in builtinKeys && it !in entries }
        val builtinChanged = old.any { (key, entry) ->
            key in builtinKeys && entries[key]?.let { text(it) != text(entry) || name(it) != name(entry) } ?: false
        }
        return customLost || builtinChanged
    }

    private fun rewrittenAtOnce(entries: Map<String, JsonObject>): Boolean {
        if (entries.values.any { it.containsKey(UPDATED) }) return false
        val times = entries.values.map { created(it) ?: return false }
        return Duration.between(times.min(), times.max()) <= SAME_TIME
    }

    private fun JsonObject.entries(): Map<String, JsonObject>? {
        val overrides = this[OVERRIDES] as? JsonObject ?: return null
        return overrides.mapValues { (_, value) -> value as? JsonObject ?: return null }
    }

    private fun created(entry: JsonObject): Instant? =
        string(entry, CREATED)?.let { runCatching { Instant.parse(it) }.getOrNull() }

    private fun text(entry: JsonObject): String? = string(entry, TEXT)

    private fun name(entry: JsonObject): String? = string(entry, NAME)

    private fun string(entry: JsonObject, field: String): String? =
        (entry[field] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
