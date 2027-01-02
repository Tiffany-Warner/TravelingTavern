package com.tiffles.travelingtavern.data.bridge

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Base64

class BridgeScriptTest {

    private val prefix = "window.__ttBridge && window.__ttBridge.selectCharacter("

    /** Pulls the single argument back out of the generated call and decodes it as JSON. */
    private fun roundTrip(id: String): String {
        val script = BridgeScript.call("selectCharacter", JsonPrimitive(id))
        val argument = script.removePrefix(prefix).removeSuffix(");")
        return Json.parseToJsonElement(argument).jsonPrimitive.content
    }

    @Test
    fun `a call without arguments has empty parentheses`() {
        assertEquals(
            "window.__ttBridge && window.__ttBridge.requestCharacters();",
            BridgeScript.call("requestCharacters")
        )
    }

    @Test
    fun `a plain id is written as a quoted text`() {
        assertEquals("$prefix\"Bob.png\");", BridgeScript.call("selectCharacter", JsonPrimitive("Bob.png")))
    }

    @Test
    fun `quotes, backslashes and script breakers survive unchanged`() {
        val ids = listOf(
            "O'Brien \"The Bard\".png",
            "back\\slash.png",
            "\"); alert(1); (\"",
            "</script><script>alert(1)</script>",
            "line\nbreak\ttab.png"
        )
        ids.forEach { assertEquals(it, roundTrip(it)) }
    }

    @Test
    fun `spaces and unicode survive unchanged`() {
        val ids = listOf("Seraphina the Kind.png", "Ангел.png", "雪.png", "Rosé 🌹.png")
        ids.forEach { assertEquals(it, roundTrip(it)) }
    }

    @Test
    fun `line and paragraph separators are escaped`() {
        val id = "a b c"
        val script = BridgeScript.call("selectCharacter", JsonPrimitive(id))

        assertFalse(script.contains(' '))
        assertFalse(script.contains(' '))
        assertEquals(id, roundTrip(id))
    }

    @Test
    fun `stylesheet travels as base64 that decodes back to the exact css`() {
        val css = "body.tt-clean #chat::before { content: \"it's \\ fine\"; }\n/* ünïcode — ✓ */\n"
        val script = BridgeScript.installStyle("tt-clean-theme", css)

        val args = Json.parseToJsonElement(
            "[" + script.removePrefix("window.__ttBridge && window.__ttBridge.installStyle(").removeSuffix(");") + "]"
        ).jsonArray
        val decoded = String(Base64.getDecoder().decode(args[1].jsonPrimitive.content), Charsets.UTF_8)

        assertEquals("tt-clean-theme", args[0].jsonPrimitive.content)
        assertEquals(css, decoded)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `function names other than plain identifiers are rejected`() {
        BridgeScript.call("selectCharacter(1);alert")
    }

    @Test
    fun `a message with quotes, backslashes, newlines, emoji and a slash command reaches the page unchanged`() {
        val texts = listOf(
            "She said \"hi\" and it's fine",
            "a back\\slash and a </script> tag",
            "line one\nline two\r\nline three",
            "emoji \uD83D\uDE00\uD83D\uDC4D\uD83C\uDFFD and line\u2028separator\u2029paragraph",
        )
        texts.forEach { text ->
            val script = BridgeScript.call("sendMessage", JsonPrimitive("s1"), JsonPrimitive(text))
            val argument = script
                .removePrefix("window.__ttBridge && window.__ttBridge.sendMessage(\"s1\",")
                .removeSuffix(");")

            val breaksLine = listOf('\n', '\r', '\u2028', '\u2029').any { it in script }
            assertFalse("line break left in: $script", breaksLine)
            assertEquals(text, Json.parseToJsonElement(argument).jsonPrimitive.content)
        }
    }

    @Test
    fun `theme colors travel as one object`() {
        val script = BridgeScript.setTheme(PageTheme(dark = true, colors = mapOf("primaryContainer" to "#5A4300")))
        assertEquals(
            """window.__ttBridge && window.__ttBridge.setTheme({"dark":true,"colors":{"primaryContainer":"#5A4300"}});""",
            script
        )
    }

    @Test
    fun `setTextScale sends the factor as a number`() {
        assertEquals("window.__ttBridge && window.__ttBridge.setTextScale(1.375);", BridgeScript.setTextScale(1.375))
    }

    @Test
    fun `persona input leaves out fields it doesn't change`() {
        val json = PersonaInput(description = "Says \"{{user}}\" | twice").toJson()

        assertEquals(setOf("description"), json.keys)
        assertEquals("Says \"{{user}}\" | twice", json.getValue("description").jsonPrimitive.content)
        assertEquals(
            setOf("name", "title", "description", "picture"),
            PersonaInput("Ash", "", "", "data:image/jpeg;base64,AA==").toJson().keys
        )
    }

    @Test
    fun `updateCharacter carries quotes, backslashes, newlines, macros and emoji unchanged`() {
        val description = "She said \"hi\" | {{char}} \\ back\nline two sep 🐉"
        val firstMessage = "Hi {{user}} | \"q\"\r\n😀"
        val script = BridgeScript.call(
            "updateCharacter",
            JsonPrimitive("u1"),
            JsonPrimitive("Ash \"1\".png"),
            CharacterInput(mapOf("description" to description, "firstMessage" to firstMessage)).toJson()
        )
        val arguments = Json.parseToJsonElement(
            "[" + script.removePrefix("window.__ttBridge && window.__ttBridge.updateCharacter(").removeSuffix(");") + "]"
        ).jsonArray

        assertFalse("line break left in: $script", listOf('\n', '\r', ' ', ' ').any { it in script })
        assertEquals("u1", arguments[0].jsonPrimitive.content)
        assertEquals("Ash \"1\".png", arguments[1].jsonPrimitive.content)
        val fields = arguments[2].jsonObject
        assertEquals(setOf("description", "firstMessage"), fields.keys)
        assertEquals(description, fields.getValue("description").jsonPrimitive.content)
        assertEquals(firstMessage, fields.getValue("firstMessage").jsonPrimitive.content)
    }

    @Test
    fun `character changes send only the changed fields`() {
        assertEquals(setOf("picture"), CharacterInput(picture = "data:image/jpeg;base64,AA==").toJson().keys)
        assertEquals(setOf("firstMessage"), CharacterInput(mapOf("firstMessage" to "")).toJson().keys)
        assertEquals(
            setOf("description", "firstMessage", "picture"),
            CharacterInput(mapOf("description" to "d", "firstMessage" to "f"), "data:image/jpeg;base64,AA==").toJson().keys
        )
        assertEquals(emptySet<String>(), CharacterInput().toJson().keys)
    }

    @Test
    fun `a character's text and picture never show in toString`() {
        val text = CharacterInput(mapOf("name" to "secret words", "notes" to "more words"), "data:image/jpeg;base64,AA==").toString()

        assertFalse(text, "secret" in text || "more" in text || "base64" in text)
    }

    @Test
    fun `lease calls are guarded by the lease's presence`() {
        assertEquals("window.__ttLease && window.__ttLease.useHere();", BridgeScript.leaseCall("useHere"))
        assertEquals("window.__ttLease && window.__ttLease.onForeground();", BridgeScript.leaseCall("onForeground"))
        listOf("takeOverAnyway", "turnOffProtection", "turnProtectionOn", "refresh").forEach {
            assertEquals("window.__ttLease && window.__ttLease.$it();", BridgeScript.leaseCall(it))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `only the lease's own functions can be called`() {
        BridgeScript.leaseCall("start")
    }

    @Test
    fun `connectApi carries a key with quotes, backslashes, newlines and line separators safely`() {
        val key = "a\"b'c\\d\ne</script>\u2028f\u2029g"
        val input = ApiConnectInput("openai", "custom", null, key, "http://192.0.2.1:5001/v1", null)
        val script = BridgeScript.call("connectApi", JsonPrimitive("ac1"), input.toJson())

        val breaksLine = listOf('\n', '\r', '\u2028', '\u2029').any { it in script }
        assertFalse(breaksLine)
        val args = Json.parseToJsonElement("[" + script.removePrefix("window.__ttBridge && window.__ttBridge.connectApi(").removeSuffix(");") + "]").jsonArray
        assertEquals(key, args[1].jsonObject["key"]!!.jsonPrimitive.content)
    }

    @Test
    fun `connectApi leaves out a blank key, address and model`() {
        val json = ApiConnectInput("openai", "openrouter", null, "  ", "", null).toJson()

        assertEquals(setOf("api", "source"), json.keys)
    }

    @Test
    fun `an API key never shows in toString`() {
        assertFalse(ApiConnectInput("openai", "openrouter", null, "sk-secret", null, null).toString().contains("sk-secret"))
    }

    @Test
    fun `setVisualNovel sends the look, and null for off`() {
        assertEquals(
            """window.__ttBridge && window.__ttBridge.setVisualNovel({"immersion":false,"full":false,"top":232,"tint":"#252525","typing":true});""",
            BridgeScript.setVisualNovel(PageVisualNovel(immersion = false, full = false, top = 232, tint = "#252525", typing = true))
        )
        assertEquals("window.__ttBridge && window.__ttBridge.setVisualNovel(null);", BridgeScript.setVisualNovel(null))
    }
}
