package com.tiffles.travelingtavern.data.bridge

import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.domain.model.presets.RulesState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BridgeMessageParserTest {

    private fun parse(raw: String) = BridgeMessageParser.parse(raw)

    @Test
    fun `ready`() {
        assertEquals(BridgeMessage.Ready, parse("""{"v":1,"type":"ready"}"""))
    }

    @Test
    fun `setupNeeded`() {
        assertEquals(BridgeMessage.SetupNeeded, parse("""{"v":1,"type":"setupNeeded"}"""))
    }

    @Test
    fun `characters with and without a full picture and a greeting`() {
        val raw = """
            {"v":1,"type":"characters","items":[
              {"id":"Seraphina.png","name":"Seraphina","avatarUrl":"http://h:8000/thumbnail?type=avatar&file=Seraphina.png","fullAvatarUrl":"http://h:8000/characters/Seraphina.png","hasGreeting":true},
              {"id":"Bob.png","name":"Bob","avatarUrl":"http://h:8000/thumbnail?type=avatar&file=Bob.png","hasGreeting":null},
              {"id":"New.png","name":"New","avatarUrl":"http://h:8000/thumbnail?type=avatar&file=New.png"}
            ]}
        """.trimIndent()

        val message = parse(raw) as BridgeMessage.Characters

        assertEquals(listOf("Seraphina.png", "Bob.png", "New.png"), message.items.map { it.id })
        assertEquals(listOf("http://h:8000/characters/Seraphina.png", null, null), message.items.map { it.fullAvatarUrl })
        assertEquals(listOf(true, null, null), message.items.map { it.hasGreeting })
    }

    @Test
    fun `characters carry whether they have a greeting, null when unknown`() {
        val raw = """
            {"v":1,"type":"characters","items":[
              {"id":"Bob.png","name":"Bob","avatarUrl":"http://192.0.2.1:8000/a","hasGreeting":true},
              {"id":"Amy.png","name":"Amy","avatarUrl":"http://192.0.2.1:8000/b","hasGreeting":false},
              {"id":"Lazy.png","name":"Lazy","avatarUrl":"http://192.0.2.1:8000/c","hasGreeting":null},
              {"id":"Old.png","name":"Old","avatarUrl":"http://192.0.2.1:8000/d"}
            ]}
        """.trimIndent()

        val message = parse(raw) as BridgeMessage.Characters

        assertEquals(listOf(true, false, null, null), message.items.map { it.hasGreeting })
    }

    @Test
    fun `characters carry the full-size avatar when the bridge sends it`() {
        val raw = """
            {"v":1,"type":"characters","items":[
              {"id":"Bob.png","name":"Bob","avatarUrl":"http://h:8000/thumbnail?type=avatar&file=Bob.png","fullAvatarUrl":"http://h:8000/characters/Bob.png"},
              {"id":"Old.png","name":"Old","avatarUrl":"http://h:8000/thumbnail?type=avatar&file=Old.png"}
            ]}
        """.trimIndent()

        val message = parse(raw) as BridgeMessage.Characters

        assertEquals("http://h:8000/characters/Bob.png", message.items[0].fullAvatarUrl)
        assertNull(message.items[1].fullAvatarUrl)
    }

    @Test
    fun `recent chats with a message, an empty chat and missing fields`() {
        val raw = """
            {"v":1,"type":"recentChats","items":[
              {"characterId":"Bob.png","chatFile":"Bob - 2026-11-19","lastMessage":"Hi there","lastMessageAt":1794925197539,"messageCount":17},
              {"characterId":"Oliver.png","lastMessage":null,"lastMessageAt":1794943178395,"messageCount":0},
              {"characterId":"New.png"}
            ]}
        """.trimIndent()

        val message = parse(raw) as BridgeMessage.RecentChats

        assertEquals(
            listOf(
                RecentChatDto("Bob.png", chatFile = "Bob - 2026-11-19", lastMessage = "Hi there", lastMessageAt = 1794925197539L, messageCount = 17),
                RecentChatDto("Oliver.png", lastMessage = null, lastMessageAt = 1794943178395L, messageCount = 0),
                RecentChatDto("New.png")
            ),
            message.items
        )
        // A row without a count stays unknown (null), not 0, so the Chats tab doesn't hide it.
        assertNull(message.items[2].messageCount)
    }

    @Test
    fun `recent chats with a row missing its character id are rejected as malformed`() {
        assertNull(parse("""{"v":1,"type":"recentChats","items":[{"lastMessage":"x"}]}"""))
    }

    @Test
    fun `chat opened needs a request id and a character id, the chat file is optional`() {
        assertEquals(
            BridgeMessage.ChatOpened(requestId = "r1", characterId = "Tide Pods.png", chatFile = "Tide Pods - 2026-11-19"),
            parse("""{"v":1,"type":"chatOpened","requestId":"r1","characterId":"Tide Pods.png","chatFile":"Tide Pods - 2026-11-19"}""")
        )
        assertEquals(
            BridgeMessage.ChatOpened(requestId = "r1", characterId = "Tide Pods.png"),
            parse("""{"v":1,"type":"chatOpened","requestId":"r1","characterId":"Tide Pods.png","chatFile":null}""")
        )
        assertNull(parse("""{"v":1,"type":"chatOpened","characterId":"Tide Pods.png"}"""))
        assertNull(parse("""{"v":1,"type":"chatOpened","requestId":"r1"}"""))
    }

    @Test
    fun `chat changed with a character and with none`() {
        assertEquals(
            BridgeMessage.ChatChanged(characterId = "Bob.png", chatFile = "Bob - 1"),
            parse("""{"v":1,"type":"chatChanged","characterId":"Bob.png","chatFile":"Bob - 1"}""")
        )
        assertEquals(
            BridgeMessage.ChatChanged(characterId = "Bob.png"),
            parse("""{"v":1,"type":"chatChanged","characterId":"Bob.png"}""")
        )
        assertEquals(
            BridgeMessage.ChatChanged(characterId = null),
            parse("""{"v":1,"type":"chatChanged","characterId":null}""")
        )
    }

    @Test
    fun `message received`() {
        assertEquals(
            BridgeMessage.MessageReceived(characterId = "Bob.png", messageId = 14),
            parse("""{"v":1,"type":"messageReceived","characterId":"Bob.png","messageId":14}""")
        )
    }

    @Test
    fun `error with and without a source`() {
        assertEquals(
            BridgeMessage.Error(message = "Unknown character", source = null),
            parse("""{"v":1,"type":"error","message":"Unknown character"}""")
        )
        assertEquals(
            BridgeMessage.Error(message = "selectCharacter failed: x", source = "selectCharacter"),
            parse("""{"v":1,"type":"error","message":"selectCharacter failed: x","source":"selectCharacter"}""")
        )
    }

    @Test
    fun `chatSaved`() {
        assertEquals(BridgeMessage.ChatSaved, parse("""{"v":1,"type":"chatSaved"}"""))
        assertEquals(BridgeMessage.ChatSaved, parse("""{"v":1,"type":"chatSaved","status":500}"""))
    }

    @Test
    fun `serviceRequest`() {
        assertEquals(BridgeMessage.ServiceRequest(running = true), parse("""{"v":1,"type":"serviceRequest","running":true}"""))
        assertEquals(BridgeMessage.ServiceRequest(running = false), parse("""{"v":1,"type":"serviceRequest","running":false}"""))
        assertNull(parse("""{"v":1,"type":"serviceRequest"}"""))
    }

    @Test
    fun `chatSaved without a version or malformed is dropped`() {
        assertNull(parse("""{"type":"chatSaved"}"""))
        assertNull(parse("""{"v":1,"type":"chatSaved""""))
    }

    @Test
    fun `unknown type is kept as unknown, not dropped`() {
        assertEquals(BridgeMessage.Unknown("somethingNew"), parse("""{"v":2,"type":"somethingNew","x":1}"""))
    }

    @Test
    fun `extra fields are ignored`() {
        assertEquals(BridgeMessage.Ready, parse("""{"v":1,"type":"ready","extra":{"a":1}}"""))
    }

    @Test
    fun `malformed json is dropped`() {
        assertNull(parse("not json"))
        assertNull(parse("""{"v":1,"type":"ready""""))
        assertNull(parse("[]"))
        assertNull(parse(""))
    }

    @Test
    fun `missing version or type is dropped`() {
        assertNull(parse("""{"type":"ready"}"""))
        assertNull(parse("""{"v":"one","type":"ready"}"""))
        assertNull(parse("""{"v":1}"""))
        assertNull(parse("""{"v":1,"type":5}"""))
    }

    @Test
    fun `missing or wrongly typed required fields are dropped`() {
        assertNull(parse("""{"v":1,"type":"characters"}"""))
        assertNull(parse("""{"v":1,"type":"characters","items":[{"id":"Bob.png"}]}"""))
        assertNull(parse("""{"v":1,"type":"messageReceived","characterId":"Bob.png"}"""))
        assertNull(parse("""{"v":1,"type":"messageReceived","messageId":"fourteen"}"""))
        assertNull(parse("""{"v":1,"type":"error"}"""))
    }

    @Test
    fun `lorebooks with links, a missing count and defaults`() {
        val raw = """
            {"v":1,"type":"lorebooks","items":[
              {"name":"Eldoria","entryCount":4,"global":false,"characterIds":["default_Seraphina.png"],"personaNames":[]},
              {"name":"Rules","entryCount":null,"global":true,"characterIds":[],"personaNames":[""]},
              {"name":"Bare"}
            ]}
        """.trimIndent()

        val items = (parse(raw) as BridgeMessage.Lorebooks).items

        assertEquals(LorebookDto("Eldoria", 4, false, listOf("default_Seraphina.png"), emptyList()), items[0])
        assertEquals(LorebookDto("Rules", null, true, emptyList(), listOf("")), items[1])
        assertEquals(LorebookDto("Bare"), items[2])
    }

    @Test
    fun `lorebooks tell Primary ties from Additional ones, and older pages without the field parse`() {
        val raw = """
            {"v":1,"type":"lorebooks","items":[
              {"name":"Eldoria","characterIds":["Mara.png","Elias.png"],"primaryCharacterIds":["Mara.png"]},
              {"name":"Old","characterIds":["Elias.png"]}
            ]}
        """.trimIndent()

        val items = (parse(raw) as BridgeMessage.Lorebooks).items

        assertEquals(listOf("Mara.png"), items[0].primaryCharacterIds)
        assertEquals(listOf("Mara.png", "Elias.png"), items[0].characterIds)
        assertEquals(emptyList<String>(), items[1].primaryCharacterIds)
    }

    @Test
    fun `lorebooks with any picture value still parse`() {
        val raw = """
            {"v":1,"type":"lorebooks","items":[
              {"name":"A","picture":{"type":"character","avatar":"Bob.png"}},
              {"name":"B","picture":"not an object"},
              {"name":"C","picture":null},
              {"name":"D","picture":[1,2]}
            ]}
        """.trimIndent()

        val items = (parse(raw) as BridgeMessage.Lorebooks).items

        assertEquals(listOf("A", "B", "C", "D"), items.map { it.name })
    }

    @Test
    fun `lorebook entries`() {
        val raw = """
            {"v":1,"type":"lorebookEntries","requestId":"lb1","name":"Eldoria","entries":[
              {"uid":0,"title":"eldoria","keys":["eldoria","wood"],"content":"A forest","enabled":true},
              {"uid":3,"title":"","keys":[],"content":"","enabled":false,"memory":true}
            ]}
        """.trimIndent()

        val message = parse(raw) as BridgeMessage.LorebookEntries

        assertEquals("lb1", message.requestId)
        assertEquals(LorebookEntryDto(0, "eldoria", listOf("eldoria", "wood"), "A forest", true), message.entries[0])
        assertEquals(false, message.entries[1].enabled)
        assertEquals(listOf(false, true), message.entries.map { it.memory })
    }

    @Test
    fun `lorebook results and token counts`() {
        assertEquals(
            BridgeMessage.LorebookResult(requestId = "lb2", ok = true, name = "Kingdoms"),
            parse("""{"v":1,"type":"lorebookResult","requestId":"lb2","ok":true,"name":"Kingdoms"}""")
        )
        assertEquals(
            BridgeMessage.LorebookResult(requestId = "lb3", ok = false, error = "exists"),
            parse("""{"v":1,"type":"lorebookResult","requestId":"lb3","ok":false,"error":"exists"}""")
        )
        assertEquals(
            BridgeMessage.LorebookResult(requestId = "lb4", ok = true, uid = 7),
            parse("""{"v":1,"type":"lorebookResult","requestId":"lb4","ok":true,"uid":7}""")
        )
        assertEquals(BridgeMessage.TokenCount("lb5", 16), parse("""{"v":1,"type":"tokenCount","requestId":"lb5","count":16}"""))
    }

    @Test
    fun `chat lorebook answers, with defaults for missing fields`() {
        assertEquals(
            BridgeMessage.ChatLorebook(requestId = "lb6", ok = true, name = "Old Docks", memoryBooks = true),
            parse("""{"v":1,"type":"chatLorebook","requestId":"lb6","ok":true,"name":"Old Docks","memoryBooks":true}""")
        )
        assertEquals(
            BridgeMessage.ChatLorebook(requestId = "lb7", ok = true),
            parse("""{"v":1,"type":"chatLorebook","requestId":"lb7","ok":true,"name":null}""")
        )
        assertEquals(
            BridgeMessage.ChatLorebook(requestId = "lb8", ok = false, error = "notFound"),
            parse("""{"v":1,"type":"chatLorebook","requestId":"lb8","ok":false,"error":"notFound"}""")
        )
        assertEquals(
            BridgeMessage.LorebookResult(requestId = "lb9", ok = false, error = "busy"),
            parse("""{"v":1,"type":"lorebookResult","requestId":"lb9","ok":false,"error":"busy"}""")
        )
    }

    @Test
    fun `personas with badges, and defaults for missing fields`() {
        val raw = """
            {"v":1,"type":"personas","items":[
              {"avatarId":"1-Mira.png","name":"Mira","title":"Bard","description":"Sings.","pictureUrl":"http://192.0.2.1:8000/thumbnail?type=persona&file=1-Mira.png","isActive":true,"isDefault":true},
              {"avatarId":"user-default.png"}
            ]}
        """.trimIndent()

        val items = (parse(raw) as BridgeMessage.Personas).items

        assertEquals(
            PersonaDto("1-Mira.png", "Mira", "Bard", "Sings.", "http://192.0.2.1:8000/thumbnail?type=persona&file=1-Mira.png", true, true),
            items[0]
        )
        assertEquals(PersonaDto("user-default.png"), items[1])
    }

    @Test
    fun `persona results`() {
        assertEquals(
            BridgeMessage.PersonaResult(requestId = "pe1", ok = true, avatarId = "123-Ash.png"),
            parse("""{"v":1,"type":"personaResult","requestId":"pe1","ok":true,"avatarId":"123-Ash.png"}""")
        )
        assertEquals(
            BridgeMessage.PersonaResult(requestId = "pe2", ok = false, error = "notFound"),
            parse("""{"v":1,"type":"personaResult","requestId":"pe2","ok":false,"error":"notFound"}""")
        )
        val details = parse("""{"v":1,"type":"personaResult","requestId":"pe3","ok":true,"persona":{"avatarId":"a.png","name":"A","description":"Full text"}}""")
        assertEquals("Full text", (details as BridgeMessage.PersonaResult).persona?.description)
    }

    @Test
    fun `character results, ok and failed`() {
        assertEquals(
            BridgeMessage.CharacterResult(requestId = "ch1", ok = true, avatar = "Ash.png"),
            parse("""{"v":1,"type":"characterResult","requestId":"ch1","ok":true,"avatar":"Ash.png"}""")
        )
        assertEquals(
            BridgeMessage.CharacterResult(requestId = "ch2", ok = false, error = "failed"),
            parse("""{"v":1,"type":"characterResult","requestId":"ch2","ok":false,"error":"failed"}""")
        )
    }

    @Test
    fun `character results carry Delete character's errors`() {
        assertEquals(
            BridgeMessage.CharacterResult(requestId = "d1", ok = false, error = "notFound"),
            parse("""{"v":1,"type":"characterResult","requestId":"d1","ok":false,"error":"notFound"}""")
        )
        assertEquals(
            BridgeMessage.CharacterResult(requestId = "d2", ok = false, error = "busy"),
            parse("""{"v":1,"type":"characterResult","requestId":"d2","ok":false,"error":"busy"}""")
        )
    }

    @Test
    fun `character results ignore unknown fields and drop missing required ones`() {
        assertEquals(
            BridgeMessage.CharacterResult(requestId = "ch3", ok = true),
            parse("""{"v":1,"type":"characterResult","requestId":"ch3","ok":true,"extra":42}""")
        )
        assertNull(parse("""{"v":1,"type":"characterResult","ok":true,"avatar":"Ash.png"}"""))
        assertNull(parse("""{"v":1,"type":"characterResult","requestId":"ch4"}"""))
        assertNull(parse("""{"v":1,"type":"characterResult","requestId":"ch5","ok":"yes"}"""))
    }

    @Test
    fun `character cards, ok and failed`() {
        assertEquals(
            BridgeMessage.CharacterCard(
                requestId = "cc1", ok = true, name = "Ash", description = "Says \"hi\"\n{{char}}", firstMessage = ""
            ),
            parse(
                """{"v":1,"type":"characterCard","requestId":"cc1","ok":true,"name":"Ash",""" +
                    """"description":"Says \"hi\"\n{{char}}","firstMessage":""}"""
            )
        )
        assertEquals(
            BridgeMessage.CharacterCard(requestId = "cc2", ok = false, error = "notFound"),
            parse("""{"v":1,"type":"characterCard","requestId":"cc2","ok":false,"error":"notFound"}""")
        )
    }

    @Test
    fun `import answers and character ids`() {
        assertEquals(
            BridgeMessage.ImportResult(requestId = "ci1", ok = true, avatar = "Ash.png"),
            parse("""{"v":1,"type":"importResult","requestId":"ci1","ok":true,"avatar":"Ash.png"}""")
        )
        assertEquals(
            BridgeMessage.ImportResult(requestId = "ci1", ok = false, error = "noCharacter"),
            parse("""{"v":1,"type":"importResult","requestId":"ci1","ok":false,"error":"noCharacter"}""")
        )
        assertEquals(
            BridgeMessage.CharacterIds(requestId = "ci2", ok = true, ids = listOf("Ash.png", "Wren.png")),
            parse("""{"v":1,"type":"characterIds","requestId":"ci2","ok":true,"ids":["Ash.png","Wren.png"]}""")
        )
        assertEquals(BridgeMessage.CharacterIds("ci2", ok = false), parse("""{"v":1,"type":"characterIds","requestId":"ci2","ok":false}"""))
        assertNull(parse("""{"v":1,"type":"characterIds","requestId":"ci2","ok":true,"ids":"Ash.png"}"""))
    }

    @Test
    fun `character cards ignore unknown fields, allow missing text and drop missing required ones`() {
        assertEquals(
            BridgeMessage.CharacterCard(requestId = "cc3", ok = true, name = "Ash"),
            parse("""{"v":1,"type":"characterCard","requestId":"cc3","ok":true,"name":"Ash","nickname":"x"}""")
        )
        assertNull(parse("""{"v":1,"type":"characterCard","ok":true,"name":"Ash"}"""))
        assertNull(parse("""{"v":1,"type":"characterCard","requestId":"cc4"}"""))
        assertNull(parse("""{"v":1,"type":"characterCard","requestId":"cc5","ok":true,"name":42}"""))
    }

    @Test
    fun `a character card's toString never shows its text`() {
        val text = BridgeMessage.CharacterCard(
            requestId = "cc6", ok = true, name = "Ash", description = "secret words", firstMessage = "more words", notes = "secret note"
        ).toString()

        assertFalse(text, "Ash" in text || "secret" in text || "more" in text)
    }

    @Test
    fun `new chat results, opened, only saved and failed with a copy left behind`() {
        assertEquals(
            BridgeMessage.NewChatResult(requestId = "n1", ok = true, chatFile = "Mara - 2"),
            parse("""{"v":1,"type":"newChatResult","requestId":"n1","ok":true,"chatFile":"Mara - 2"}""")
        )
        assertEquals(
            BridgeMessage.NewChatResult(requestId = "n2", ok = false, chatFile = "Mara - 2", error = "notOpened"),
            parse("""{"v":1,"type":"newChatResult","requestId":"n2","ok":false,"error":"notOpened","chatFile":"Mara - 2"}""")
        )
        val failed = parse("""{"v":1,"type":"newChatResult","requestId":"n3","ok":false,"error":"saveFailed","copy":"Harbor Part 2"}""")
        assertEquals(BridgeMessage.NewChatResult(requestId = "n3", ok = false, error = "saveFailed", copy = "Harbor Part 2"), failed)
        assertFalse("Harbor" in failed.toString())
        assertNull(parse("""{"v":1,"type":"newChatResult","ok":true}"""))
    }

    @Test
    fun `Mind read's state and the answer to its switch`() {
        assertEquals(
            BridgeMessage.MindRead(characterId = "Theo.png", chatFile = "Theo - 1", on = true),
            parse("""{"v":1,"type":"mindRead","characterId":"Theo.png","chatFile":"Theo - 1","on":true}""")
        )
        assertNull(parse("""{"v":1,"type":"mindRead","characterId":"Theo.png","chatFile":"Theo - 1"}"""))
        assertEquals(
            BridgeMessage.MindReadResult(requestId = "m1", ok = false, error = "busy"),
            parse("""{"v":1,"type":"mindReadResult","requestId":"m1","ok":false,"error":"busy"}""")
        )
        assertNull(parse("""{"v":1,"type":"mindReadResult","ok":true}"""))
    }

    @Test
    fun `Real time and the answer to a change, never logging where they live`() {
        val setting = parse(
            """{"v":1,"type":"realTime","requestId":"t1","characterId":"Haru.png","ok":true,"isNewer":false,"on":true,""" +
                """"zone":"Asia/Tokyo","city":"Osaka","about":"A baker"}"""
        )
        assertEquals(BridgeMessage.RealTime("t1", "Haru.png", ok = true, on = true, zone = "Asia/Tokyo", city = "Osaka", about = "A baker"), setting)
        assertFalse("Asia" in setting.toString() || "Osaka" in setting.toString() || "baker" in setting.toString())
        assertEquals(
            BridgeMessage.RealTime("t2", "Haru.png", ok = false),
            parse("""{"v":1,"type":"realTime","requestId":"t2","characterId":"Haru.png","ok":false}""")
        )
        assertNull(parse("""{"v":1,"type":"realTime","requestId":"t3","ok":true}"""))
        assertEquals(
            BridgeMessage.RealTimeResult("t4", "Haru.png", ok = false, error = "busy"),
            parse("""{"v":1,"type":"realTimeResult","requestId":"t4","characterId":"Haru.png","ok":false,"error":"busy"}""")
        )
        assertNull(parse("""{"v":1,"type":"realTimeResult","requestId":"t5","ok":true}"""))
    }

    @Test
    fun `the presets, never logging a name, and the answers to a switch and a rename`() {
        val presets = parse("""{"v":1,"type":"presets","isChatCompletion":true,"apiName":"Chat Completion","names":["Secret"],"selected":null}""")
        assertEquals(BridgeMessage.Presets(true, "Chat Completion", listOf("Secret")), presets)
        assertFalse("Secret" in presets.toString())
        assertEquals(
            BridgeMessage.PresetResult("p1", ok = false, error = "unsaved"),
            parse("""{"v":1,"type":"presetResult","requestId":"p1","ok":false,"error":"unsaved"}""")
        )
        assertEquals(
            BridgeMessage.PresetNames("p2", ok = true, hasOld = true),
            parse("""{"v":1,"type":"presetNames","requestId":"p2","ok":true,"hasOld":true,"hasNew":false}""")
        )
        assertNull(parse("""{"v":1,"type":"presets","isChatCompletion":true}"""))
    }

    @Test
    fun `an imported preset and its rules, never logging what they hold`() {
        val added = parse("""{"v":1,"type":"presetResult","requestId":"p1","ok":true,"name":"Secret"}""")
        val adding = parse("""{"v":1,"type":"presetAdding","requestId":"p1","name":"Secret","names":["Secret 0"]}""")
        val rules = parse("""{"v":1,"type":"presetRules","requestId":"p2","ok":true,"on":true,"rules":[{"scriptName":"Secret"}]}""")
        val list = parse(
            """{"v":1,"type":"presets","isChatCompletion":true,"apiName":"x","names":["Secret"],"selected":null,"rules":[{"name":"Secret","count":4,"on":false}]}"""
        )
        assertEquals("Secret", (added as BridgeMessage.PresetResult).name)
        assertEquals("Secret" to listOf("Secret 0"), (adding as BridgeMessage.PresetAdding).let { it.name to it.names })
        assertEquals(1, (rules as BridgeMessage.PresetRules).rules.size)
        assertEquals(mapOf("Secret" to RulesState(4, on = false)), (list as BridgeMessage.Presets).toDomain().rules)
        listOf(added, adding, rules, list).forEach { assertFalse("Secret" in it.toString()) }
    }

    @Test
    fun `an imported lorebook, never logging its name`() {
        val adding = parse("""{"v":1,"type":"lorebookAdding","requestId":"l1","name":"Secret"}""")
        val result = parse("""{"v":1,"type":"lorebookResult","requestId":"l1","ok":true,"name":"Secret"}""")
        assertEquals(BridgeMessage.LorebookAdding("l1", "Secret"), adding)
        listOf(adding, result).forEach { assertFalse("Secret" in it.toString()) }
        assertNull(parse("""{"v":1,"type":"lorebookAdding","requestId":"l1"}"""))
    }

    @Test
    fun `the app's prompts and the answer to a change, never logging a text`() {
        val prompts = parse(
            """{"v":1,"type":"appPrompts","requestId":"p1","ok":true,"isNewer":false,"every":3,""" +
                """"prompts":[{"id":"stir","text":"A storm","original":"Something","isEdited":true}]}"""
        )
        assertEquals(
            BridgeMessage.AppPrompts("p1", ok = true, every = 3, prompts = listOf(AppPromptDto("stir", "A storm", "Something", true))),
            prompts
        )
        assertFalse("storm" in prompts.toString())
        assertEquals(
            BridgeMessage.AppPrompts("p4", ok = true, every = null, prompts = listOf(AppPromptDto("time", "A", "A", false), AppPromptDto("away", "B", "C", true))),
            parse(
                """{"v":1,"type":"appPrompts","requestId":"p4","ok":true,"isNewer":false,"every":null,"prompts":[""" +
                    """{"id":"time","text":"A","original":"A","isEdited":false},{"id":"away","text":"B","original":"C","isEdited":true}]}"""
            )
        )
        assertEquals(BridgeMessage.AppPrompts("p2", ok = false), parse("""{"v":1,"type":"appPrompts","requestId":"p2","ok":false}"""))
        assertEquals(
            BridgeMessage.AppPromptResult("p3", ok = false, error = "newer"),
            parse("""{"v":1,"type":"appPromptResult","requestId":"p3","ok":false,"error":"newer"}""")
        )
        assertNull(parse("""{"v":1,"type":"appPromptResult","ok":true}"""))
    }

    @Test
    fun `voice messages, whose text stays out of logs`() {
        assertEquals(BridgeMessage.VoiceSettings("phone"), parse("""{"v":1,"type":"voiceSettings","service":"phone"}"""))
        assertEquals(
            BridgeMessage.VoiceSettingsResult("v1", ok = false, error = "newer"),
            parse("""{"v":1,"type":"voiceSettingsResult","requestId":"v1","ok":false,"error":"newer"}""")
        )
        val make = parse("""{"v":1,"type":"voiceMake","requestId":"v2","characterId":"Theo.png","text":"Call me."}""")
        assertEquals(BridgeMessage.VoiceMake("v2", "Theo.png", "Call me."), make)
        assertFalse("Call me" in make.toString())
        assertEquals(
            BridgeMessage.VoiceNoteResult("v4", ok = false, error = "busy"),
            parse("""{"v":1,"type":"voiceNoteResult","requestId":"v4","ok":false,"error":"busy"}""")
        )
        assertNull(parse("""{"v":1,"type":"voiceNoteResult","ok":true}"""))
        val heard = parse("""{"v":1,"type":"voiceTextResult","requestId":"v6","ok":true,"text":"Call me."}""")
        assertEquals(BridgeMessage.VoiceTextResult("v6", ok = true, text = "Call me."), heard)
        assertFalse(heard.toString().contains("Call me"))
        val tapped = parse(
            """{"v":1,"type":"voiceNoteTapped","action":"fix","characterId":"Theo.png","chatFile":"Theo - 1","messageId":3,""" +
                """"sendDate":"today","text":"Call me.","isLatest":false,"replyBy":null}"""
        )
        assertEquals(BridgeMessage.VoiceNoteTapped("fix", "Theo.png", "Theo - 1", 3, "today", "Call me.", isLatest = false), tapped)
        assertFalse(tapped.toString().contains("Call me"))
        for (action in listOf("key", "check")) {
            assertEquals(BridgeMessage.VoiceSetUpTapped(action), parse("""{"v":1,"type":"voiceSetUpTapped","action":"$action"}"""))
        }
        assertNull(parse("""{"v":1,"type":"voiceSetUpTapped","action":"new one"}"""))
        assertNull(parse("""{"v":1,"type":"voiceSetUpTapped"}"""))
        assertEquals(
            BridgeMessage.VoiceFixResult("v7", ok = false, error = "noReply"),
            parse("""{"v":1,"type":"voiceFixResult","requestId":"v7","ok":false,"error":"noReply"}""")
        )
        assertEquals(BridgeMessage.VoiceCancel("v2"), parse("""{"v":1,"type":"voiceCancel","requestId":"v2"}"""))
        assertNull(parse("""{"v":1,"type":"voiceMake","requestId":"v2","characterId":"Theo.png"}"""))
        assertNull(parse("""{"v":1,"type":"voiceSettings"}"""))
        val other = parse("""{"v":1,"type":"voiceSettings","service":"other","otherAddress":"https://192.0.2.1/v1","otherKeyAddress":null,"everyone":null}""")
        assertEquals("VoiceSettings(service=other)", other.toString())
        val sample = parse("""{"v":1,"type":"voiceSample","requestId":"v3","ok":true,"audio":"AQID"}""")
        assertEquals(BridgeMessage.VoiceSample("v3", ok = true, audio = "AQID"), sample)
        assertFalse(sample.toString().contains("AQID"))
        assertEquals(
            BridgeMessage.VoiceSample("v3", ok = false, error = "new one"),
            parse("""{"v":1,"type":"voiceSample","requestId":"v3","ok":false,"error":"new one"}""")
        )
        assertEquals(BridgeMessage.VoiceList("v4", ok = false), parse("""{"v":1,"type":"voiceList","requestId":"v4","ok":false}"""))
        assertEquals(
            BridgeMessage.VoiceList("v4", ok = false, error = "noKey"),
            parse("""{"v":1,"type":"voiceList","requestId":"v4","ok":false,"error":"noKey"}""")
        )
        assertNull(parse("""{"v":1,"type":"voiceConnectResult","ok":true}"""))
        assertNull(parse("""{"v":1,"type":"voiceList","requestId":"v4","ok":true,"voices":[{"name":"No id","key":"k"}]}"""))
        assertNull(parse("""{"v":1,"type":"voiceModels","requestId":"v5","ok":true,"models":[{"id":"a"}]}"""))
    }

    @Test
    fun `a recent chat says whether SillyTavern marks it as changed`() {
        val raw = """{"v":1,"type":"recentChats","items":[{"characterId":"Bob.png","tainted":true},{"characterId":"New.png"}]}"""
        assertEquals(listOf(true, false), (parse(raw) as BridgeMessage.RecentChats).items.map { it.tainted })
    }

    @Test
    fun `a recent chat has SillyTavern's id of the chat, when there is one`() {
        val raw = """{"v":1,"type":"recentChats","items":[{"characterId":"Bob.png","chatId":"id-1"},{"characterId":"Old.png","chatId":null}]}"""
        assertEquals(listOf("id-1", null), (parse(raw) as BridgeMessage.RecentChats).items.map { it.chatId })
    }

    @Test
    fun `malformed picture messages are dropped`() {
        assertNull(parse("""{"v":1,"type":"pictureState","isMaking":"yes"}"""))
        assertNull(parse("""{"v":1,"type":"pictureState","problem":{"error":"late"}}"""))
        assertNull(parse("""{"v":1,"type":"pictureResult","ok":true}"""))
        assertNull(parse("""{"v":1,"type":"pictureRefused","error":[]}"""))
        assertNull(parse("""{"v":1,"type":"pictureOpened","characterId":"a","chatFile":"b","sendDate":"c","messageId":4,"pictures":[{}]}"""))
        assertNull(parse("""{"v":1,"type":"pictureDeleted","ok":true}"""))
        assertNull(parse("""{"v":1,"type":"pictureSetUp","isSelfie":true}"""))
        assertNull(parse("""{"v":1,"type":"gallery","requestId":"r","ok":true,"files":[{}]}"""))
        assertNull(parse("""{"v":1,"type":"galleryDeleted","ok":true}"""))
        assertNull(parse("""{"v":1,"type":"pictureDescribe","isSent":"x"}"""))
        assertNull(parse("""{"v":1,"type":"pictureChange","cardId":"a"}"""))
    }

    @Test
    fun `an emotion is read, and never shows in the log`() {
        val emotion = parse("""{"v":1,"type":"emotion","characterId":"Ivy.png","chatFile":"one","label":"joy","score":0.8}""")
        assertEquals(BridgeMessage.Emotion("Ivy.png", "one", "joy", 0.8), emotion)
        assertEquals("Emotion", emotion.toString())
        assertEquals(BridgeMessage.Emotion("Ivy.png", "one"), parse("""{"v":1,"type":"emotion","characterId":"Ivy.png","chatFile":"one","label":null,"score":0}"""))
        assertNull(parse("""{"v":1,"type":"emotion","label":"joy"}"""))
        assertEquals(BridgeMessage.VisualNovelRest(rest = false), parse("""{"v":1,"type":"visualNovelRest","rest":false}"""))
        assertNull(parse("""{"v":1,"type":"visualNovelRest"}"""))
        assertNull(parse("""{"v":1,"type":"visualNovelRest","rest":{}}"""))
        assertEquals(BridgeMessage.EmotionsReady, parse("""{"v":1,"type":"emotionsReady"}"""))
        assertEquals(BridgeMessage.EmotionsPrepared("r", ok = false, error = "failed"), parse("""{"v":1,"type":"emotionsPrepared","requestId":"r","ok":false,"error":"failed"}"""))
    }

    @Test
    fun `expression pictures are read, and never show in the log`() {
        val list = parse("""{"v":1,"type":"expressions","requestId":"r","ok":true,"files":[{"label":"joy","path":"/characters/Ivy/joy.png?t=1"}]}""")
        assertEquals(BridgeMessage.Expressions("r", ok = true, files = listOf(BridgeMessage.Expressions.Item("/characters/Ivy/joy.png?t=1"))), list)
        assertFalse("Ivy" in list.toString() || "Ivy" in (list as BridgeMessage.Expressions).files.toString())
        assertEquals(
            BridgeMessage.ExpressionResult("r", ok = false, error = "login"),
            parse("""{"v":1,"type":"expressionResult","requestId":"r","ok":false,"error":"login"}""")
        )
        assertNull(parse("""{"v":1,"type":"expressions","requestId":"r","ok":true,"files":[{}]}"""))
        assertNull(parse("""{"v":1,"type":"expressionResult","ok":true}"""))
    }

    @Test
    fun `malformed persona messages are dropped`() {
        assertNull(parse("""{"v":1,"type":"personas"}"""))
        assertNull(parse("""{"v":1,"type":"personas","items":[{"name":"No id"}]}"""))
        assertNull(parse("""{"v":1,"type":"personas","items":[{"avatarId":"a.png","isActive":"yes"}]}"""))
        assertNull(parse("""{"v":1,"type":"personaResult","ok":true}"""))
    }

    @Test
    fun `malformed lorebook messages are dropped`() {
        assertNull(parse("""{"v":1,"type":"lorebooks","items":[{"entryCount":3}]}"""))
        assertNull(parse("""{"v":1,"type":"lorebookEntries","requestId":"lb1","name":"E","entries":[{"title":"no uid"}]}"""))
        assertNull(parse("""{"v":1,"type":"lorebookResult","ok":true}"""))
        assertNull(parse("""{"v":1,"type":"tokenCount","requestId":"lb5","count":"many"}"""))
    }

    @Test
    fun `generation state`() {
        assertEquals(BridgeMessage.GenerationState(true), parse("""{"v":1,"type":"generationState","running":true}"""))
        assertEquals(BridgeMessage.GenerationState(false), parse("""{"v":1,"type":"generationState","running":false}"""))
        assertNull(parse("""{"v":1,"type":"generationState"}"""))
        assertNull(parse("""{"v":1,"type":"generationState","running":"yes"}"""))
    }

    @Test
    fun `edit state`() {
        assertEquals(BridgeMessage.EditState(true), parse("""{"v":1,"type":"editState","editing":true}"""))
        assertEquals(BridgeMessage.EditState(false), parse("""{"v":1,"type":"editState","editing":false}"""))
        assertNull(parse("""{"v":1,"type":"editState"}"""))
    }

    @Test
    fun `page stuck`() {
        assertEquals(BridgeMessage.PageStuck("chat"), parse("""{"v":1,"type":"pageStuck","cause":"chat"}"""))
        assertEquals(BridgeMessage.PageStuck(null), parse("""{"v":1,"type":"pageStuck","cause":null}"""))
        assertNull(parse("""{"v":1,"type":"pageStuck","cause":[1]}"""))
    }

    @Test
    fun `message tapped with all fields, with defaults, and malformed`() {
        assertEquals(
            BridgeMessage.MessageTapped(
                messageId = 4, sendDate = "2026-11-19T15:04:00.000Z", name = "Seraphina",
                isLatest = true, isHidden = false
            ),
            parse(
                """{"v":1,"type":"messageTapped","messageId":4,"sendDate":"2026-11-19T15:04:00.000Z","name":"Seraphina",
                "isLatest":true,"isHidden":false,"canRegenerate":true,"canContinue":true}"""
            )
        )
        assertEquals(
            BridgeMessage.MessageTapped(messageId = 0, sendDate = "", isLatest = false),
            parse("""{"v":1,"type":"messageTapped","messageId":0,"sendDate":"","isLatest":false}""")
        )
        assertNull(parse("""{"v":1,"type":"messageTapped","sendDate":"x","isLatest":false}"""))
        assertNull(parse("""{"v":1,"type":"messageTapped","messageId":"four","sendDate":"x","isLatest":false}"""))
    }

    @Test
    fun `latest action tapped is parsed for regenerate and continue`() {
        assertEquals(
            BridgeMessage.LatestActionTapped(messageId = 7, sendDate = "2026-11-29T10:00:00.000Z", action = "regenerate"),
            parse("""{"v":1,"type":"latestActionTapped","messageId":7,"sendDate":"2026-11-29T10:00:00.000Z","action":"regenerate"}""")
        )
        assertEquals(
            BridgeMessage.LatestActionTapped(messageId = 0, sendDate = "", action = "continue"),
            parse("""{"v":1,"type":"latestActionTapped","messageId":0,"sendDate":"","action":"continue"}""")
        )
    }

    @Test
    fun `latest action tapped with an unknown action or missing fields is dropped`() {
        assertNull(parse("""{"v":1,"type":"latestActionTapped","messageId":7,"sendDate":"x","action":"delete"}"""))
        assertNull(parse("""{"v":1,"type":"latestActionTapped","messageId":7,"sendDate":"x","action":"Regenerate"}"""))
        assertNull(parse("""{"v":1,"type":"latestActionTapped","messageId":7,"sendDate":"x"}"""))
        assertNull(parse("""{"v":1,"type":"latestActionTapped","sendDate":"x","action":"continue"}"""))
        assertNull(parse("""{"v":1,"type":"latestActionTapped","messageId":7,"action":"continue"}"""))
        assertNull(parse("""{"v":1,"type":"latestActionTapped","messageId":"seven","sendDate":"x","action":"continue"}"""))
    }

    @Test
    fun `chat results, ok with copied text and failed with a reason`() {
        assertEquals(
            BridgeMessage.ChatResult(requestId = "c1", ok = true, text = "Hello"),
            parse("""{"v":1,"type":"chatResult","requestId":"c1","ok":true,"text":"Hello"}""")
        )
        assertEquals(
            BridgeMessage.ChatResult(requestId = "c2", ok = false, error = "stale"),
            parse("""{"v":1,"type":"chatResult","requestId":"c2","ok":false,"error":"stale"}""")
        )
        assertNull(parse("""{"v":1,"type":"chatResult","ok":true}"""))
    }

    @Test
    fun `impersonate ready carries its text and chat`() {
        assertEquals(
            BridgeMessage.ImpersonateReady("I wave back.", "Bob.png", "Bob - 1"),
            parse("""{"v":1,"type":"impersonateReady","text":"I wave back.","characterId":"Bob.png","chatFile":"Bob - 1"}""")
        )
        assertNull(parse("""{"v":1,"type":"impersonateReady"}"""))
    }

    // Session lease (as posted by session-lease.js v0.2.0-rc.1)

    private val parkedState =
        """{"v":1,"type":"leaseState","state":"parked","reason":"held","pageId":"t1.l1","epoch":null,""" +
            """"busy":false,"connected":true,"origin":"http://192.0.2.1:8000"}"""

    @Test
    fun `leaseState with every field`() {
        val raw = """{"v":1,"type":"leaseState","state":"holder","reason":null,"pageId":"t1.l2","epoch":7,""" +
            """"busy":true,"connected":false,"origin":"http://192.0.2.1:8000"}"""

        assertEquals(
            BridgeMessage.LeaseState(
                state = "holder",
                reason = null,
                pageId = "t1.l2",
                epoch = 7L,
                busy = true,
                connected = false,
                origin = "http://192.0.2.1:8000"
            ),
            parse(raw)
        )
    }

    @Test
    fun `leaseState parked with a null epoch`() {
        val message = parse(parkedState) as BridgeMessage.LeaseState

        assertEquals("parked", message.state)
        assertEquals("held", message.reason)
        assertNull(message.epoch)
    }

    @Test
    fun `leaseState keeps an unknown state and reason`() {
        val message = parse(
            parkedState.replace("\"parked\"", "\"sleeping\"").replace("\"held\"", "\"napping\"")
        ) as BridgeMessage.LeaseState

        assertEquals("sleeping", message.state)
        assertEquals("napping", message.reason)
    }

    @Test
    fun `leaseState ignores unknown fields`() {
        val message = parse(parkedState.replace("\"busy\"", "\"since\":5,\"busy\""))

        assertEquals("t1.l1", (message as BridgeMessage.LeaseState).pageId)
    }

    @Test
    fun `leaseState actions are kept as sent, unknown strings included`() {
        val parsed = parse(parkedState.replace("}", ",\"actions\":[\"useHere\",\"dance\"]}"))

        assertEquals(listOf("useHere", "dance"), (parsed as BridgeMessage.LeaseState).actions)
    }

    @Test
    fun `leaseState without actions (an older page) still parses, with null actions`() {
        assertNull((parse(parkedState) as BridgeMessage.LeaseState).actions)
    }

    @Test
    fun `leaseState off with a null pageId parses`() {
        val parsed = parse(
            """{"v":1,"type":"leaseState","state":"off","reason":null,"pageId":null,"epoch":null,""" +
                """"busy":false,"connected":false,"origin":"http://192.0.2.1:8000","actions":["turnProtectionOn"]}"""
        ) as BridgeMessage.LeaseState

        assertEquals("off", parsed.state)
        assertNull(parsed.pageId)
    }

    @Test
    fun `leaseState missing a field or with a wrong type is dropped`() {
        assertNull(parse(parkedState.replace(",\"origin\":\"http://192.0.2.1:8000\"", "")))
        assertNull(parse(parkedState.replace("\"reason\":\"held\",", "")))
        assertNull(parse(parkedState.replace("\"epoch\":null", "\"epoch\":\"three\"")))
        assertNull(parse(parkedState.replace("\"busy\":false", "\"busy\":\"no\"")))
        assertNull(parse(parkedState.replace("\"connected\":true", "\"connected\":\"yes\"")))
        assertNull(parse(parkedState.replace("\"pageId\":\"t1.l1\"", "\"pageId\":7")))
    }

    @Test
    fun `leaseInfo with an extension and without one`() {
        assertEquals(
            BridgeMessage.LeaseInfo(
                leaseVersion = 1,
                extensionVersion = "0.2.0",
                extensionLeaseVersion = 1,
                stVersion = "1.19.1",
                untestedServer = false
            ),
            parse(
                """{"v":1,"type":"leaseInfo","leaseVersion":1,"extensionVersion":"0.2.0",""" +
                    """"extensionLeaseVersion":1,"stVersion":"1.19.1","untestedServer":false}"""
            )
        )
        assertEquals(
            BridgeMessage.LeaseInfo(
                leaseVersion = 1,
                extensionVersion = null,
                extensionLeaseVersion = null,
                stVersion = null,
                untestedServer = true
            ),
            parse(
                """{"v":1,"type":"leaseInfo","leaseVersion":1,"extensionVersion":null,""" +
                    """"extensionLeaseVersion":null,"stVersion":null,"untestedServer":true}"""
            )
        )
    }

    @Test
    fun `leaseInfo missing its version or with a wrong type is dropped`() {
        assertNull(
            parse(
                """{"v":1,"type":"leaseInfo","extensionVersion":null,"extensionLeaseVersion":null,""" +
                    """"stVersion":null,"untestedServer":true}"""
            )
        )
        assertNull(
            parse(
                """{"v":1,"type":"leaseInfo","leaseVersion":"one","extensionVersion":null,""" +
                    """"extensionLeaseVersion":null,"stVersion":null,"untestedServer":true}"""
            )
        )
    }

    @Test
    fun `leaseNotice keeps known and unknown kinds`() {
        assertEquals(
            BridgeMessage.LeaseNotice("replyNotStarted"),
            parse("""{"v":1,"type":"leaseNotice","kind":"replyNotStarted"}""")
        )
        assertEquals(
            BridgeMessage.LeaseNotice("notConnected"),
            parse("""{"v":1,"type":"leaseNotice","kind":"notConnected"}""")
        )
        assertEquals(
            BridgeMessage.LeaseNotice("somethingNew"),
            parse("""{"v":1,"type":"leaseNotice","kind":"somethingNew"}""")
        )
        assertNull(parse("""{"v":1,"type":"leaseNotice"}"""))
    }

    @Test
    fun `connectResult keeps its outcome as sent`() {
        assertEquals(
            BridgeMessage.ConnectResult(requestId = "r1", outcome = "alreadyConnecting", connected = false),
            parse("""{"v":1,"type":"connectResult","requestId":"r1","outcome":"alreadyConnecting","connected":false}""")
        )
        assertEquals(
            BridgeMessage.ConnectResult(requestId = "r1", outcome = "somethingNew", connected = true),
            parse("""{"v":1,"type":"connectResult","requestId":"r1","outcome":"somethingNew","connected":true}""")
        )
        assertNull(parse("""{"v":1,"type":"connectResult","requestId":"r1","outcome":"pressed"}"""))
    }

    @Test
    fun `extensionResult carries status and upToDate`() {
        assertEquals(
            BridgeMessage.ExtensionResult(requestId = "r1", ok = true, status = 200, upToDate = false),
            parse("""{"v":1,"type":"extensionResult","requestId":"r1","ok":true,"status":200,"upToDate":false}""")
        )
        assertEquals(
            BridgeMessage.ExtensionResult(requestId = "r1", ok = false, status = 409, upToDate = null),
            parse("""{"v":1,"type":"extensionResult","requestId":"r1","ok":false,"status":409,"upToDate":null}""")
        )
        assertNull(parse("""{"v":1,"type":"extensionResult","requestId":"r1","ok":true}"""))
        assertNull(parse("""{"v":1,"type":"extensionResult","requestId":"r1","ok":"yes","status":200,"upToDate":null}"""))
    }

    @Test
    fun `lease messages without a version are not ours`() {
        assertNull(parse(parkedState.replace("\"v\":1,", "")))
    }

    @Test
    fun `apiConnection with sources, types and profiles`() {
        val raw = """
            {"v":1,"type":"apiConnection","api":"openai","chatSource":"custom","textType":"koboldcpp",
             "connected":true,"bypassed":true,"model":"mock-model","autoConnect":false,
             "apis":[{"id":"openai","name":"Chat Completion","setUp":true},{"id":"koboldhorde","name":"AI Horde","setUp":false}],
             "chatSources":[
               {"id":"custom","name":"Custom (OpenAI-compatible)","setUp":true,"key":"optional","keyLabel":null,
                "hasAddress":true,"address":"http://192.0.2.1:5001/v1","modelKind":"text","model":"mock-model"},
               {"id":"azure_openai","name":"Azure OpenAI","setUp":false}],
             "textTypes":[{"id":"koboldcpp","name":"KoboldCpp","setUp":true,"key":"optional","keyLabel":"home",
                "hasAddress":true,"address":"","modelKind":"server","model":null}],
             "profilesAvailable":true,"profiles":[{"id":"p1","name":"Mock"}],"selectedProfile":"p1"}
        """.trimIndent()

        val message = parse(raw) as BridgeMessage.ApiConnection

        assertEquals("openai", message.api)
        assertEquals(true, message.bypassed)
        assertEquals(listOf("openai", "koboldhorde"), message.apis.map { it.id })
        assertEquals(listOf(true, false), message.chatSources.map { it.setUp })
        assertNull(message.chatSources[0].keyLabel)
        assertEquals("http://192.0.2.1:5001/v1", message.chatSources[0].address)
        assertEquals("home", message.textTypes[0].keyLabel)
        assertEquals(listOf(ConnectionProfileDto("p1", "Mock")), message.profiles)
        assertEquals("p1", message.selectedProfile)
    }

    @Test
    fun `apiConnection with only the required fields`() {
        val message = parse("""{"v":1,"type":"apiConnection","api":"koboldhorde","connected":false}""") as BridgeMessage.ApiConnection

        assertEquals("koboldhorde", message.api)
        assertEquals(false, message.connected)
        assertEquals(false, message.profilesAvailable)
        assertEquals(emptyList<ApiSetupDto>(), message.chatSources)
    }

    @Test
    fun `apiConnection with unknown fields still parses`() {
        val raw = """{"v":1,"type":"apiConnection","api":"openai","connected":true,"future":1,
            "chatSources":[{"id":"x","setUp":true,"key":"required","modelKind":"list","extra":"y"}]}"""

        val message = parse(raw) as BridgeMessage.ApiConnection

        assertEquals("x", message.chatSources.single().id)
    }

    @Test
    fun `apiConnection missing api or connected is dropped`() {
        assertNull(parse("""{"v":1,"type":"apiConnection","connected":true}"""))
        assertNull(parse("""{"v":1,"type":"apiConnection","api":"openai"}"""))
        assertNull(parse("""{"v":1,"type":"apiConnection","api":"openai","connected":"yes"}"""))
    }

    @Test
    fun `apiConnectResult and apiResult`() {
        assertEquals(
            BridgeMessage.ApiConnectResult("ac1", "keyFailed", false),
            parse("""{"v":1,"type":"apiConnectResult","requestId":"ac1","outcome":"keyFailed","connected":false}""")
        )
        assertEquals(
            BridgeMessage.ApiConnectResult("ac2", "somethingNew", true),
            parse("""{"v":1,"type":"apiConnectResult","requestId":"ac2","outcome":"somethingNew","connected":true,"extra":1}""")
        )
        assertEquals(BridgeMessage.ApiResult("ac3", true), parse("""{"v":1,"type":"apiResult","requestId":"ac3","ok":true}"""))
    }

    @Test
    fun `apiConnectResult and apiResult with missing fields are dropped`() {
        assertNull(parse("""{"v":1,"type":"apiConnectResult","requestId":"ac1","connected":false}"""))
        assertNull(parse("""{"v":1,"type":"apiConnectResult","outcome":"connected","connected":true}"""))
        assertNull(parse("""{"v":1,"type":"apiResult","requestId":"ac3"}"""))
        assertNull(parse("""{"v":1,"type":"apiResult","ok":true}"""))
    }

    @Test
    fun `apiModels with and without models`() {
        assertEquals(
            BridgeMessage.ApiModels("ac1", true, listOf(ApiModelDto("vendor/a", "Vendor: A"), ApiModelDto("b"))),
            parse("""{"v":1,"type":"apiModels","requestId":"ac1","ok":true,"models":[{"id":"vendor/a","name":"Vendor: A"},{"id":"b"}]}""")
        )
        assertEquals(BridgeMessage.ApiModels("ac2", false), parse("""{"v":1,"type":"apiModels","requestId":"ac2","ok":false}"""))
        assertNull(parse("""{"v":1,"type":"apiModels","ok":true}"""))
        assertNull(parse("""{"v":1,"type":"apiModels","requestId":"ac3","ok":true,"models":[{"name":"no id"}]}"""))
    }

    @Test
    fun `apiResult carries an optional name`() {
        assertEquals(
            BridgeMessage.ApiResult("ac1", true, "custom mock-model - Default"),
            parse("""{"v":1,"type":"apiResult","requestId":"ac1","ok":true,"name":"custom mock-model - Default"}""")
        )
    }

    @Test
    fun `reload answers without their request id are rejected as malformed`() {
        assertNull(parse("""{"v":1,"type":"reloadable"}"""))
        assertNull(parse("""{"v":1,"type":"reloadWaiting","reason":"reply"}"""))
        assertNull(parse("""{"v":1,"type":"reloadWaiting","requestId":7}"""))
        assertEquals(BridgeMessage.ReloadWaiting("r1", "failed"), parse("""{"v":1,"type":"reloadWaiting","requestId":"r1","reason":"failed"}"""))
    }

    @Test
    fun `the place in a chat is read, null at its end, and a broken one is dropped`() {
        assertEquals(
            BridgeMessage.ChatPlace("Ada.png", "Ada - 1", "{\"id\":3}"),
            parse("""{"v":1,"type":"chatPlace","characterId":"Ada.png","chatFile":"Ada - 1","place":"{\"id\":3}"}""")
        )
        assertEquals(
            BridgeMessage.ChatPlace("Ada.png", "Ada - 1", null),
            parse("""{"v":1,"type":"chatPlace","characterId":"Ada.png","chatFile":"Ada - 1","place":null}""")
        )
        assertNull(parse("""{"v":1,"type":"chatPlace","characterId":"Ada.png"}"""))
    }
}
