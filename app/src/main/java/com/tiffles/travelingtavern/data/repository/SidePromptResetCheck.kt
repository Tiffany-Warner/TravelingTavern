package com.tiffles.travelingtavern.data.repository

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Duration
import java.time.Instant

/**
 * Tells whether Memory Books reset its side prompt file: it rewrites the whole file with its
 * built-ins and no sets when it can't read the file, so every prompt then has the same `createdAt`
 * (within a second) with `updatedAt` equal to it, and those times are new. A reset counts only when
 * it lost something the phone's copy has: a prompt or a set is missing, or a built-in's name, prompt,
 * response format or on/off state differs.
 *
 * The new times tell a reset from a file never edited, whose prompts also share one time with
 * `updatedAt` equal to it, and from a prompt or set deleted on the desktop: there the times stay
 * those of the phone's copy.
 */
internal object SidePromptResetCheck {
    private const val PROMPTS = "prompts"
    private const val SETS = "sets"
    private const val CREATED = "createdAt"
    private const val UPDATED = "updatedAt"
    private val COMPARED = listOf("name", "prompt", "responseFormat", "enabled")
    private val SAME_TIME: Duration = Duration.ofSeconds(1)

    /** True when [file] looks like Memory Books' reset and lost something [stored] has. */
    fun isReset(file: JsonObject, stored: JsonObject, builtinKeys: Set<String>): Boolean {
        val prompts = file.objects(PROMPTS) ?: return false
        val old = stored.objects(PROMPTS) ?: return false
        if (prompts.isEmpty() || !rewrittenAtOnce(prompts)) return false
        val rewritten = prompts.any { (key, prompt) -> old[key]?.let { time(it, CREATED) != time(prompt, CREATED) } ?: false }
        if (!rewritten) return false
        val promptLost = old.keys.any { it !in prompts }
        val setLost = stored.objects(SETS).orEmpty().keys.any { it !in file.objects(SETS).orEmpty() }
        val builtinChanged = old.any { (key, prompt) ->
            key in builtinKeys && prompts[key]?.let { now -> COMPARED.any { field -> now[field] != prompt[field] } } ?: false
        }
        return promptLost || setLost || builtinChanged
    }

    private fun rewrittenAtOnce(prompts: Map<String, JsonObject>): Boolean {
        val times = prompts.values.map { prompt ->
            val created = time(prompt, CREATED) ?: return false
            if (time(prompt, UPDATED) != created) return false
            created
        }
        return Duration.between(times.min(), times.max()) <= SAME_TIME
    }

    /** The objects in [field] by key; null when it isn't an object of objects. */
    private fun JsonObject.objects(field: String): Map<String, JsonObject>? {
        val map = this[field] as? JsonObject ?: return null
        return map.mapValues { (_, value: JsonElement) -> value as? JsonObject ?: return null }
    }

    private fun time(entry: JsonObject, field: String): Instant? =
        (entry[field] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { runCatching { Instant.parse(it) }.getOrNull() }
}
