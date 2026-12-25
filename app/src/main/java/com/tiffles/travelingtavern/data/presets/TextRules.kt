package com.tiffles.travelingtavern.data.presets

import com.tiffles.travelingtavern.domain.model.presets.PresetRules
import com.tiffles.travelingtavern.domain.model.presets.RuleChange
import com.tiffles.travelingtavern.domain.model.presets.RuleEffect
import com.tiffles.travelingtavern.domain.model.presets.RulePlace
import com.tiffles.travelingtavern.domain.model.presets.TextRule
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Works out what a preset's text rules do, from their own fields (SillyTavern's regex scripts, as in 1.19.1's regex
 * extension). Never runs one.
 */
object TextRules {

    /** The rules in a preset's file. */
    fun of(preset: JsonObject): PresetRules =
        of((preset["extensions"] as? JsonObject)?.get("regex_scripts") as? JsonArray ?: JsonArray(emptyList()))

    /** The rules in [scripts]. Anything in it that isn't a rule is left out. */
    fun of(scripts: JsonArray): PresetRules {
        val (off, on) = scripts.filterIsInstance<JsonObject>().partition { it.isTrue("disabled") }
        return PresetRules(on.map(::ruleOf), off.size)
    }

    fun ruleOf(script: JsonObject): TextRule {
        val replacement = script.text("replaceString")
        return TextRule(
            name = script.text("scriptName")?.trim()?.takeIf { it.isNotEmpty() },
            change = replacement?.let(::changeOf),
            places = placesOf(script["placement"]),
            effect = effectOf(script),
            hosts = replacement?.let(::hostsIn).orEmpty(),
            finds = script.text("findRegex"),
            replacesWith = replacement,
            leavesOut = (script["trimStrings"] as? JsonArray).orEmpty().mapNotNull { it.asText()?.takeIf(String::isNotEmpty) },
            newestMessage = script.depth("minDepth"),
            oldestMessage = script.depth("maxDepth")
        )
    }

    private fun changeOf(replacement: String): RuleChange = when {
        replacement.isEmpty() -> RuleChange.Removes
        holdsHtml(replacement) -> RuleChange.OwnLayout
        FOUND_TEXT.containsMatchIn(replacement) -> RuleChange.Changes
        else -> RuleChange.Replaces
    }

    /** A tag browsers know. Others, such as `<status>`, are only text to SillyTavern's users and models. */
    private fun holdsHtml(text: String): Boolean {
        val lastEnd = text.lastIndexOf('>')
        return TAG_START.findAll(text).takeWhile { it.range.last < lastEnd }.any { it.groupValues[1].lowercase() in HTML_TAGS }
    }

    /** SillyTavern only knows numbers here. */
    private fun placesOf(placement: JsonElement?): List<RulePlace> {
        val numbers = (placement as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { value -> !value.isString }?.content }
        return PLACES.filterKeys { it in numbers }.values.toList()
    }

    private fun effectOf(script: JsonObject): RuleEffect {
        val shown = script.isTrue("markdownOnly")
        val sent = script.isTrue("promptOnly")
        return when {
            shown && sent -> RuleEffect.ShownAndSent
            shown -> RuleEffect.Shown
            sent -> RuleEffect.Sent
            else -> RuleEffect.Saved
        }
    }

    private fun hostsIn(text: String): List<String> = WEB_ADDRESS.findAll(text)
        .map { it.groupValues[1].substringAfterLast('@').substringBefore(':').lowercase().take(MAX_HOST_LENGTH) }
        .filter { it.isNotEmpty() }
        .distinct().toList()

    /** As SillyTavern reads a switch: anything but false, 0, nothing and an empty text is on. */
    private fun JsonObject.isTrue(key: String): Boolean = when (val value = get(key)) {
        null, JsonNull -> false
        is JsonPrimitive -> if (value.isString) value.content.isNotEmpty() else value.content != "false" && value.content.toDoubleOrNull() != 0.0
        else -> true
    }

    private fun JsonObject.text(key: String): String? = get(key)?.asText()

    private fun JsonElement.asText(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.depth(key: String): Int? = (get(key) as? JsonPrimitive)?.content?.trim()?.toIntOrNull()?.takeIf { it >= 0 }

    private val PLACES = mapOf(
        "1" to RulePlace.YourMessages,
        "2" to RulePlace.Replies,
        "3" to RulePlace.SlashCommands,
        "5" to RulePlace.LorebookEntries,
        "6" to RulePlace.Thinking
    )

    /** `$1`, `$<name>` and `{{match}}`: a part of what was found. */
    private val FOUND_TEXT = Regex("""\$\d|\$<|\{\{match\}\}""", RegexOption.IGNORE_CASE)

    /** Not `$<name>`, which is found text. */
    private val TAG_START = Regex("""(?<!\$)</?([a-zA-Z][a-zA-Z0-9]*)""")

    /** With its scheme, or without one right after a quote, bracket or equals sign, as in `src="//example.com"`. */
    private val WEB_ADDRESS = Regex("""(?:https?:[\\/]{2,}|(?<=["'(=])//)([^\\/?#\s"'<>()]+)""", RegexOption.IGNORE_CASE)
    private const val MAX_HOST_LENGTH = 100

    private val HTML_TAGS = (
        "a abbr address article aside audio b base bdi bdo blockquote body br button canvas caption center cite code col " +
            "colgroup dd del details dfn dialog div dl dt em embed fieldset figcaption figure font footer form frame h1 h2 h3 h4 " +
            "h5 h6 head header hr html i iframe img input ins kbd label legend li link main map mark marquee menu meta meter nav " +
            "object ol optgroup option output p param picture pre progress q rp rt ruby s samp script section select small source " +
            "span strike strong style sub sup svg table tbody td template textarea tfoot th thead time tr track tt u ul var video wbr"
        ).split(' ').toSet()
}
