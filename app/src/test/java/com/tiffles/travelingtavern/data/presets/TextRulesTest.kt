package com.tiffles.travelingtavern.data.presets

import com.tiffles.travelingtavern.domain.model.presets.RuleChange
import com.tiffles.travelingtavern.domain.model.presets.RuleEffect
import com.tiffles.travelingtavern.domain.model.presets.RulePlace
import com.tiffles.travelingtavern.domain.model.presets.TextRule
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class TextRulesTest {

    private fun rule(json: String): TextRule = TextRules.ruleOf(Json.parseToJsonElement(json).jsonObject)

    private fun putting(text: String): TextRule = TextRules.ruleOf(buildJsonObject { put("replaceString", JsonPrimitive(text)) })

    @Test
    fun `each kind of replacement text is described as what the rule does`() {
        val expected = mapOf(
            "" to RuleChange.Removes,
            "<b>x</b>" to RuleChange.OwnLayout,
            "<div class=\"card\">$1</div>" to RuleChange.OwnLayout,
            "<script>alert(1)</script>" to RuleChange.OwnLayout,
            "$1" to RuleChange.Changes,
            "*$<name>*" to RuleChange.Changes,
            "({{match}})" to RuleChange.Changes,
            "\"" to RuleChange.Replaces,
            " " to RuleChange.Replaces,
            "a < b and c > d" to RuleChange.Replaces,
            "<status>calm</status>" to RuleChange.Replaces,
            "costs $" to RuleChange.Replaces
        )
        expected.forEach { (text, change) -> assertEquals(text, change, putting(text).change) }
    }

    @Test
    fun `a rule's places are listed in a fixed order, without unknown ones`() {
        val all = listOf(RulePlace.YourMessages, RulePlace.Replies, RulePlace.SlashCommands, RulePlace.LorebookEntries, RulePlace.Thinking)
        assertEquals(all, rule("""{"placement":[6,5,3,2,1]}""").places)
        assertEquals(listOf(RulePlace.Replies), rule("""{"placement":[2,0,4,9]}""").places)
        listOf("{}", """{"placement":[]}""", """{"placement":[0]}""", """{"placement":"2"}""", """{"placement":null}""").forEach {
            assertEquals(it, emptyList<RulePlace>(), rule(it).places)
        }
    }

    @Test
    fun `whether a rule changes what is shown, sent or saved`() {
        val expected = mapOf(
            """{"markdownOnly":true,"promptOnly":false}""" to RuleEffect.Shown,
            """{"promptOnly":true}""" to RuleEffect.Sent,
            """{"markdownOnly":true,"promptOnly":true}""" to RuleEffect.ShownAndSent,
            """{"markdownOnly":false,"promptOnly":null}""" to RuleEffect.Saved,
            """{"markdownOnly":0,"promptOnly":""}""" to RuleEffect.Saved,
            "{}" to RuleEffect.Saved
        )
        expected.forEach { (json, effect) -> assertEquals(json, effect, rule(json).effect) }
    }

    @Test
    fun `the addresses a rule links to are listed once per host, without login or port`() {
        val text = """<img src="https://Cards.example.com:8443/a.png"> <a href='http://user:pass@b.example.com/x?y'>b</a>
            <img src="//c.example.com/i"> https://cards.example.com/b // not a link"""
        assertEquals(listOf("cards.example.com", "b.example.com", "c.example.com"), putting(text).hosts)
        assertEquals(emptyList<String>(), putting("no link, www or not").hosts)
    }

    @Test
    fun `a rule's exact texts are kept as they are in the file`() {
        val rule = rule(
            """{"scriptName":" Hide ","findRegex":"/<status>/g","replaceString":"","trimStrings":["[","",3],"minDepth":0,"maxDepth":"4"}"""
        )
        assertEquals("Hide", rule.name)
        assertEquals("/<status>/g" to "", rule.finds to rule.replacesWith)
        assertEquals(listOf("["), rule.leavesOut)
        assertEquals(0 to 4, rule.newestMessage to rule.oldestMessage)
    }

    @Test
    fun `missing or damaged fields are left empty`() {
        listOf("{}", """{"scriptName":"  ","replaceString":7,"findRegex":[],"trimStrings":"x","minDepth":-1,"maxDepth":null}""").forEach {
            assertEquals(it, TextRule(null, change = null, places = emptyList(), effect = RuleEffect.Saved), rule(it))
        }
        assertEquals(0, TextRules.of(Json.parseToJsonElement("""[null,"x",[]]""").jsonArray).rules.size)
    }

    @Test
    fun `a very long rule is read completely and within two seconds`() {
        listOf("<a".repeat(25_000), "<".repeat(50_000), "https://".repeat(6_000), "a".repeat(50_000)).forEach { text ->
            val start = System.nanoTime()
            assertEquals(text, putting(text).replacesWith)
            assertFalse((System.nanoTime() - start) > 2_000_000_000)
        }
    }

    @Test
    fun `the content of a text rule never shows in the log`() {
        val rule = rule("""{"scriptName":"Secret","findRegex":"Secret","replaceString":"Secret"}""")
        assertFalse("Secret" in rule.toString())
        assertNull(rule.newestMessage)
    }
}
