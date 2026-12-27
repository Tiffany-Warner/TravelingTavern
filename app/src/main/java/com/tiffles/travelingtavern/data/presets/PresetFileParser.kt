package com.tiffles.travelingtavern.data.presets

import com.tiffles.travelingtavern.data.media.isCharacterCard
import com.tiffles.travelingtavern.data.media.jsonObjectOf
import com.tiffles.travelingtavern.domain.model.presets.PresetFile
import com.tiffles.travelingtavern.domain.model.presets.PresetFileResult
import com.tiffles.travelingtavern.domain.model.presets.PresetImportFailure
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** Tells from a file's content alone what it is: phones often call a `.json` something else. */
object PresetFileParser {

    /** [content], a file called [fileName], when it is a Chat Completion preset; else what it is instead. */
    fun parse(fileName: String, content: ByteArray): PresetFileResult {
        val file = jsonObjectOf(content) ?: return PresetFileResult.Failed(PresetImportFailure.NotAPreset)
        val failure = when {
            file.isCharacterCard() -> PresetImportFailure.IsCharacter
            file.isPreset() -> null
            file.isForTextCompletion() -> PresetImportFailure.ForTextCompletion
            else -> PresetImportFailure.NotAPreset
        }
        return if (failure != null) PresetFileResult.Failed(failure) else PresetFileResult.Read(PresetFile(fileName, content, TextRules.of(file)))
    }

    private fun JsonObject.isPreset(): Boolean =
        get("prompts") is JsonArray || get("prompt_order") is JsonArray || has("main_prompt") || has("jailbreak_prompt") ||
            has("openai_max_context", "temperature")

    private fun JsonObject.isForTextCompletion(): Boolean =
        has("temp", "rep_pen") || has("input_sequence") || has("story_string") || has("name", "content") ||
            TEXT_COMPLETION_PARTS.any { get(it) is JsonObject }

    private fun JsonObject.has(vararg keys: String): Boolean = keys.all { it in this }

    /** The parts of SillyTavern's "master export" of its formatting settings. */
    private val TEXT_COMPLETION_PARTS = listOf("instruct", "context", "sysprompt", "preset", "reasoning")
}
