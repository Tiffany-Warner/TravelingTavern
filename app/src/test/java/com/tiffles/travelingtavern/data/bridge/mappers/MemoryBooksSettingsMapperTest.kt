package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeMessageParser
import com.tiffles.travelingtavern.domain.model.memorybooks.AutoMemoryCount
import com.tiffles.travelingtavern.domain.model.memorybooks.HideAfterMemory
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettings
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileConnection
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileLock
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptRuns
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MemoryBooksSettingsMapperTest {

    private fun parse(raw: String) = BridgeMessageParser.parse(raw) as BridgeMessage.MemoryBooksSettings

    private val full = """{"v":1,"type":"memoryBooksSettings","requestId":"s1","ok":true,"checked":true,""" +
        """"settings":{"reviewMemories":true,"autoMemories":false,"autoCount":"tokens","autoMessages":50,"autoTokens":8000,""" +
        """"reviewSummaries":false,"hide":"last","keepVisible":2,"earlierMemories":3,"maxLength":0,"suggestSummaries":true,"rollBack":false,"later":"ignored"},""" +
        """"profiles":[{"index":0,"key":"k0","name":"Current SillyTavern Settings","api":"current_st","builtin":true,"readOnly":null,"prompt":"summary"},""" +
        """{"index":1,"key":"k1","name":"Main","api":"openrouter","model":"m","temperature":0.7,"prompt":"minimal","readOnly":null},""" +
        """{"index":2,"key":"k2","name":"Manual","api":"full-manual","readOnly":"ownKey"},""" +
        """{"index":4,"key":"k4","name":"Bound","api":"custom","readOnly":"boundConnection","legacyPrompt":true},""" +
        """{"index":5,"key":"","name":"Odd","api":"newer","readOnly":"unknown","temperature":9}],""" +
        """"defaultProfile":1,"providers":[{"api":"openrouter","name":"OpenRouter"}],"extra":1}"""

    @Test
    fun `every phone setting is typed`() {
        assertEquals(
            MemoryBooksSettings(
                writable = true, reviewMemories = true, autoMemories = false, autoCount = AutoMemoryCount.Tokens,
                autoMessages = 50, autoTokens = 8000, reviewSummaries = false, hide = HideAfterMemory.LastMemoryOnly,
                keepVisible = 2, earlierMemories = 3, maxLength = 0, suggestSummaries = true, rollBack = false
            ),
            parse(full).toDomain().settings
        )
    }

    @Test
    fun `a setting that Memory Books wouldn't accept reads as empty, and an unknown kind of count as messages`() {
        val raw = """{"v":1,"type":"memoryBooksSettings","requestId":"s1","ok":true,"checked":false,""" +
            """"settings":{"reviewMemories":"true","autoMemories":1,"autoCount":"words","autoMessages":4,"autoTokens":"8000",""" +
            """"hide":"some","keepVisible":51,"earlierMemories":2.5,"maxLength":-1,"suggestSummaries":"yes"}}"""
        val settings = parse(raw).toDomain().settings

        assertEquals(
            MemoryBooksSettings(
                writable = false, reviewMemories = null, autoMemories = null, autoCount = AutoMemoryCount.Messages, autoMessages = null,
                autoTokens = null, reviewSummaries = null, hide = null, keepVisible = null, earlierMemories = null, maxLength = null,
                suggestSummaries = null, rollBack = null
            ),
            settings
        )
    }

    @Test
    fun `profiles get their connection, lock and default`() {
        val setup = parse(full).toDomain()
        val (builtin, main, manual, bound, odd) = setup.profiles

        assertEquals(ProfileConnection.SameAsSillyTavern, builtin.connection)
        assertEquals(true, builtin.builtin)
        assertEquals(ProfileConnection.Provider("openrouter", "OpenRouter"), main.connection)
        assertEquals(0.7, main.temperature)
        assertEquals("minimal", main.prompt)
        assertNull(main.lock)
        assertEquals(ProfileConnection.OwnKey to ProfileLock.OwnKey, manual.connection to manual.lock)
        assertEquals(ProfileConnection.Custom to ProfileLock.BoundConnection, bound.connection to bound.lock)
        assertEquals(true, bound.oldCustomPrompt)
        assertEquals(4, bound.index)
        assertEquals(ProfileConnection.Unknown to ProfileLock.Unknown, odd.connection to odd.lock)
        assertNull(odd.temperature)
        assertEquals(main, setup.defaultProfile)
    }

    @Test
    fun `a default out of range reads as the first profile`() {
        val setup = parse(full.replace(""""defaultProfile":1""", """"defaultProfile":9""")).toDomain()
        assertEquals("k0", setup.defaultProfile?.key)
    }

    @Test
    fun `a failed answer and a created index parse`() {
        val failed = BridgeMessageParser.parse("""{"v":1,"type":"memoryBooksSettings","requestId":"s2","ok":false,"error":"readOnly"}""")
        assertEquals(BridgeMessage.MemoryBooksSettings(requestId = "s2", ok = false, error = "readOnly"), failed)
        assertEquals(5, parse(full.replace(""""extra":1""", """"created":5""")).created)
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryBooksSettings","ok":true}"""))
    }

    @Test
    fun `Memory Books' prompts are read`() {
        val raw = """{"v":1,"type":"memoryPrompts","requestId":"p1","ok":true,"prompts":[{"key":"summary","name":"Summary"}]}"""
        val prompts = BridgeMessageParser.parse(raw) as BridgeMessage.MemoryPrompts
        assertEquals(listOf("summary" to "Summary"), prompts.prompts.map { it.toDomain() }.map { it.key to it.name })
    }

    @Test
    fun `memory prompts parse with text, built-in mark, users and the write fields`() {
        val raw = """{"v":1,"type":"memoryPrompts","requestId":"p2","ok":true,"checked":true,"written":true,"created":"mine-2",""" +
            """"prompts":[{"key":"mine","name":"Mine","text":"Write JSON","builtin":false,"usedBy":["Main","Side"]},""" +
            """{"key":"minimal","name":"Minimal","builtin":true,"usedBy":[],"later":"ignored"}]}"""
        val answer = BridgeMessageParser.parse(raw) as BridgeMessage.MemoryPrompts

        assertEquals(listOf(true, true), listOf(answer.checked, answer.written))
        assertEquals("mine-2", answer.created)
        assertEquals(
            listOf(
                MemoryPrompt("mine", "Mine", "Write JSON", builtin = false, usedBy = listOf("Main", "Side")),
                MemoryPrompt("minimal", "Minimal", text = null, builtin = true)
            ),
            answer.prompts.map { it.toDomain() }
        )
        assertEquals(listOf(true, false), answer.prompts.map { it.toDomain().inFile })
    }

    @Test
    fun `a failed prompts answer carries its error`() {
        val answer = BridgeMessageParser.parse("""{"v":1,"type":"memoryPrompts","requestId":"p3","ok":false,"error":"unreadable"}""")
        assertEquals(BridgeMessage.MemoryPrompts(requestId = "p3", ok = false, error = "unreadable"), answer)
    }

    @Test
    fun `side prompts parse with when they run, Memory Assistance has no runs, a bad interval is none`() {
        val raw = """{"v":1,"type":"sidePrompts","requestId":"s1","ok":true,"checked":true,"hasSets":true,"prompts":[""" +
            """{"key":"assess","name":"Assess","enabled":true,"prompt":"P","responseFormat":"F","builtin":true,""" +
            """"runs":{"afterMemory":true,"interval":null,"manual":true}},""" +
            """{"key":"weather","name":"Weather","runs":{"interval":0},"later":"ignored"},""" +
            """{"key":"clip-review","name":"Memory Assistance","special":true}]}"""
        val answer = BridgeMessageParser.parse(raw) as BridgeMessage.SidePrompts

        assertEquals(true, answer.hasSets)
        assertEquals(
            listOf(
                SidePrompt("assess", "Assess", enabled = true, prompt = "P", responseFormat = "F", runs = SidePromptRuns(afterMemory = true, byHand = true), builtin = true),
                SidePrompt("weather", "Weather", enabled = false, prompt = "", responseFormat = ""),
                SidePrompt("clip-review", "Memory Assistance", enabled = false, prompt = "", responseFormat = "", assistance = true)
            ),
            answer.prompts.map { it.toDomain() }
        )
    }

    @Test
    fun `a refused side prompt answer carries its error and macros, one without a request id is dropped`() {
        val answer = BridgeMessageParser.parse("""{"v":1,"type":"sidePrompts","requestId":"s2","ok":false,"error":"macro","macros":["{{topic}}"]}""")
        assertEquals(BridgeMessage.SidePrompts(requestId = "s2", ok = false, error = "macro", macros = listOf("{{topic}}")), answer)
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"sidePrompts","ok":true}"""))
    }

    @Test
    fun `each change goes to the page by its name and Memory Books' value`() {
        val sent = listOf(
            MemoryBooksSettingChange.ReviewMemories(true), MemoryBooksSettingChange.AutoMemories(false),
            MemoryBooksSettingChange.Count(AutoMemoryCount.Messages), MemoryBooksSettingChange.Count(AutoMemoryCount.Tokens),
            MemoryBooksSettingChange.AutoMessages(25), MemoryBooksSettingChange.AutoTokens(4000),
            MemoryBooksSettingChange.ReviewSummaries(true), MemoryBooksSettingChange.Hide(HideAfterMemory.Nothing),
            MemoryBooksSettingChange.Hide(HideAfterMemory.UpToLastMemory), MemoryBooksSettingChange.Hide(HideAfterMemory.LastMemoryOnly),
            MemoryBooksSettingChange.KeepVisible(3), MemoryBooksSettingChange.EarlierMemories(7), MemoryBooksSettingChange.MaxLength(0)
        ).map { it.toPage() }

        assertEquals(
            listOf(
                "reviewMemories" to JsonPrimitive(true), "autoMemories" to JsonPrimitive(false),
                "autoCount" to JsonPrimitive("messages"), "autoCount" to JsonPrimitive("tokens"),
                "autoMessages" to JsonPrimitive(25), "autoTokens" to JsonPrimitive(4000),
                "reviewSummaries" to JsonPrimitive(true), "hide" to JsonPrimitive("none"),
                "hide" to JsonPrimitive("all"), "hide" to JsonPrimitive("last"),
                "keepVisible" to JsonPrimitive(3), "earlierMemories" to JsonPrimitive(7), "maxLength" to JsonPrimitive(0)
            ),
            sent
        )
    }

    @Test
    fun `profile fields leave out what is null and never send an own-key or unknown connection`() {
        assertEquals(
            buildJsonObject { put("name", "Main"); put("api", "openrouter"); put("model", ""); put("temperature", 0.5); put("prompt", "summary") },
            ProfileFields("Main", ProfileConnection.Provider("openrouter", "OpenRouter"), "", 0.5, "summary").toPage()
        )
        assertEquals(buildJsonObject { put("api", "current_st") }, ProfileFields(connection = ProfileConnection.SameAsSillyTavern).toPage())
        assertEquals(buildJsonObject { put("api", "custom") }, ProfileFields(connection = ProfileConnection.Custom).toPage())
        assertEquals(buildJsonObject { }, ProfileFields(connection = ProfileConnection.OwnKey).toPage())
        assertEquals(buildJsonObject { }, ProfileFields(connection = ProfileConnection.Unknown).toPage())
    }

    @Test
    fun `a settings answer with profiles of the wrong type is dropped, not a crash`() {
        val raw = """{"v":1,"type":"memoryBooksSettings","requestId":"s1","ok":true,"profiles":"none"}"""
        assertNull(BridgeMessageParser.parse(raw))
    }

    @Test
    fun `a prompts answer with a malformed item is dropped, not a crash`() {
        val raw = """{"v":1,"type":"memoryPrompts","requestId":"p1","ok":true,"prompts":[{"key":1}]}"""
        assertNull(BridgeMessageParser.parse(raw))
    }
}
