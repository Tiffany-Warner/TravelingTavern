package com.tiffles.travelingtavern.data.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryBooksMessageParserTest {

    @Test
    fun `a memory preview is read with every field`() {
        val raw = """{"v":1,"type":"memoryPreview","id":3,"title":"The keeper","content":"Mara met the keeper.",""" +
            """"keywords":["lighthouse","keeper"],"titleLocked":false,"scene":{"start":120,"end":160,"count":41,"profile":"Main"},""" +
            """"chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"}}"""

        assertEquals(
            BridgeMessage.MemoryPreview(
                id = 3,
                title = "The keeper",
                content = "Mara met the keeper.",
                keywords = listOf("lighthouse", "keeper"),
                titleLocked = false,
                scene = MemorySceneDto(start = 120, end = 160, count = 41, profile = "Main"),
                chat = MemoryChatDto(characterId = "Mara.png", chatFile = "Mara - 1", name = "Mara")
            ),
            BridgeMessageParser.parse(raw)
        )
    }

    @Test
    fun `missing keywords, lock, scene and name take their defaults, and unknown fields are ignored`() {
        val raw = """{"v":1,"type":"memoryPreview","id":1,"title":"T","content":"C","future":{"x":1},""" +
            """"chat":{"characterId":"Mara.png","chatFile":"Mara - 1"}}"""

        assertEquals(
            BridgeMessage.MemoryPreview(id = 1, title = "T", content = "C", chat = MemoryChatDto("Mara.png", "Mara - 1")),
            BridgeMessageParser.parse(raw)
        )
    }

    @Test
    fun `a locked title and an incomplete scene are read`() {
        val raw = """{"v":1,"type":"memoryPreview","id":2,"title":"Assess (STMB SidePrompt)","content":"C","titleLocked":true,""" +
            """"trackerName":"Assess","scene":{"start":70},"chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"}}"""

        val message = BridgeMessageParser.parse(raw) as BridgeMessage.MemoryPreview

        assertTrue(message.titleLocked)
        assertEquals("Assess", message.trackerName)
        assertEquals(MemorySceneDto(start = 70), message.scene)
    }

    @Test
    fun `a preview without its id, title, content or chat is dropped`() {
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","id":1,"title":"T","content":"C"}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","id":1,"title":"T","content":"C","chat":{"characterId":"Mara.png"}}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","title":"T","content":"C"}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","id":1,"content":"C"}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","id":1,"title":"T"}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","id":"one","title":"T","content":"C"}"""))
    }

    private val summaryChat = """"chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"}"""

    @Test
    fun `a summary preview with every field, unknown fields ignored`() {
        val raw = """{"v":1,"type":"summaryPreview","id":4,"tier":"Arc","level":1,"choices":true,"saved":2,"leftOver":1,"future":1,""" +
            """"cards":[{"index":0,"title":"T","content":"C","keywords":["a"],"keep":false,"x":1,""" +
            """"sources":[{"title":"[001] - One"}]}],$summaryChat}"""

        assertEquals(
            BridgeMessage.SummaryPreview(
                id = 4, tier = "Arc", level = 1, choices = true, saved = 2, leftOver = 1,
                cards = listOf(
                    SummaryCardDto(
                        index = 0, title = "T", content = "C", keywords = listOf("a"), keep = false,
                        sources = listOf(SummarySourceDto("[001] - One"))
                    )
                ),
                chat = MemoryChatDto("Mara.png", "Mara - 1", "Mara")
            ),
            BridgeMessageParser.parse(raw)
        )
    }

    @Test
    fun `a summary preview without its cards, choices, tier or chat, or with a broken card, is dropped`() {
        val cards = """"cards":[{"index":0,"title":"T","content":"C"}]"""
        assertTrue(BridgeMessageParser.parse("""{"v":1,"type":"summaryPreview","id":1,"tier":"Arc","choices":true,$cards,$summaryChat}""") is BridgeMessage.SummaryPreview)
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"summaryPreview","id":1,"tier":"Arc","choices":true,$summaryChat}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"summaryPreview","id":1,"tier":"Arc",$cards,$summaryChat}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"summaryPreview","id":1,"choices":true,$cards,$summaryChat}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"summaryPreview","id":1,"tier":"Arc","choices":true,$cards}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"summaryPreview","id":1,"tier":"Arc","choices":true,"cards":[{"index":0,"title":"T"}],$summaryChat}"""))
    }

    @Test
    fun `a closed preview and the answer to a preview are read`() {
        assertEquals(BridgeMessage.MemoryPreviewClosed(4), BridgeMessageParser.parse("""{"v":1,"type":"memoryPreviewClosed","id":4}"""))
        assertEquals(
            BridgeMessage.MemoryPreviewResult("mb1", ok = false, error = "gone"),
            BridgeMessageParser.parse("""{"v":1,"type":"memoryPreviewResult","requestId":"mb1","ok":false,"error":"gone"}""")
        )
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreviewClosed"}"""))
    }

    @Test
    fun `memory jobs with every field, unknown fields ignored`() {
        val raw = """{"v":1,"type":"memoryJobs","chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"},""" +
            """"jobs":[{"id":"stmb-job-1","state":"making","kind":"memory","title":"Memory","start":14,"end":15,"elapsed":42,"future":1},""" +
            """{"id":"stmb-job-2","state":"failed","kind":"other","title":"Arc","error":"No answer"}]}"""

        assertEquals(
            BridgeMessage.MemoryJobs(
                chat = MemoryChatDto("Mara.png", "Mara - 1", "Mara"),
                jobs = listOf(
                    MemoryJobDto(id = "stmb-job-1", state = "making", kind = "memory", title = "Memory", start = 14, end = 15, elapsed = 42),
                    MemoryJobDto(id = "stmb-job-2", state = "failed", kind = "other", title = "Arc", error = "No answer")
                )
            ),
            BridgeMessageParser.parse(raw)
        )
    }

    @Test
    fun `memory jobs without a chat or jobs take their defaults, an unknown state still parses`() {
        assertEquals(BridgeMessage.MemoryJobs(), BridgeMessageParser.parse("""{"v":1,"type":"memoryJobs"}"""))
        val raw = """{"v":1,"type":"memoryJobs","chat":null,"jobs":[{"id":"j","state":"someday"}]}"""
        assertEquals(BridgeMessage.MemoryJobs(chat = null, jobs = listOf(MemoryJobDto(id = "j", state = "someday"))), BridgeMessageParser.parse(raw))
    }

    @Test
    fun `a memory job without an id is malformed`() {
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryJobs","jobs":[{"state":"making"}]}"""))
    }

    @Test
    fun `the answer to a memory job's button is read`() {
        assertEquals(
            BridgeMessage.MemoryJobResult(requestId = "mbj1", ok = false, error = "gone"),
            BridgeMessageParser.parse("""{"v":1,"type":"memoryJobResult","requestId":"mbj1","ok":false,"error":"gone"}""")
        )
    }

    @Test
    fun `a memory command that is over is read, and dropped without its request id`() {
        assertEquals(BridgeMessage.MemoryCommandOver("mbm1"), BridgeMessageParser.parse("""{"v":1,"type":"memoryCommandOver","requestId":"mbm1"}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryCommandOver"}"""))
    }

    @Test
    fun `a memory book is read with its entries, and so are its state and change messages`() {
        val raw = """{"v":1,"type":"memoryBook","requestId":"mbb1","ok":true,"book":"Harbor","chatLorebook":"City","manual":true,"boundary":29,""" +
            """"messageCount":32,"processing":false,"previews":true,"overlapAllowed":false,"profile":"Main",""" +
            """"entries":[{"uid":3,"title":"004 - Sea","keys":["sea"],"content":"C","disabled":false,"kind":"memory","start":14,"end":15,"chatId":"Mara - 1"}]}"""
        val book = BridgeMessageParser.parse(raw) as BridgeMessage.MemoryBook
        assertEquals("Harbor", book.book)
        assertEquals("City", book.chatLorebook)
        assertEquals(29, book.boundary)
        assertEquals(MemoryEntryDto(uid = 3, title = "004 - Sea", keys = listOf("sea"), content = "C", kind = "memory", start = 14, end = 15, chatId = "Mara - 1"), book.entries.single())

        assertEquals(BridgeMessage.MemoryBooksState(on = true), BridgeMessageParser.parse("""{"v":1,"type":"memoryBooksState","on":true}"""))
        assertEquals(BridgeMessage.MemoryBookChanged("Harbor"), BridgeMessageParser.parse("""{"v":1,"type":"memoryBookChanged","name":"Harbor"}"""))
    }

    @Test
    fun `a memory book that couldn't be read has its error and default values`() {
        assertEquals(
            BridgeMessage.MemoryBook(requestId = "mbb2", ok = false, error = "notOpen"),
            BridgeMessageParser.parse("""{"v":1,"type":"memoryBook","requestId":"mbb2","ok":false,"error":"notOpen"}""")
        )
    }

    @Test
    fun `a picked message is read, and dropped without a whole number as its id`() {
        assertEquals(BridgeMessage.MessagePicked(12), BridgeMessageParser.parse("""{"v":1,"type":"messagePicked","id":12}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"messagePicked"}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"messagePicked","id":"x"}"""))
    }

    @Test
    fun `chat display answers are read, and dropped without their request id`() {
        assertEquals(
            BridgeMessage.ChatDisplay("d1", ok = true, line = true, jumpButton = false, clipButton = true),
            BridgeMessageParser.parse("""{"v":1,"type":"chatDisplay","requestId":"d1","ok":true,"line":true,"jumpButton":false,"clipButton":true}""")
        )
        assertEquals(BridgeMessage.ChatDisplay("d2", ok = false), BridgeMessageParser.parse("""{"v":1,"type":"chatDisplay","requestId":"d2","ok":false}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"chatDisplay","ok":true}"""))
    }

    @Test
    fun `summary messages and a waiting pop-up are read, with default values for missing fields`() {
        assertEquals(
            BridgeMessage.SummarySources(
                requestId = "r", ok = true, checked = true, book = "Harbor",
                sources = listOf(SummaryOptionDto(uid = 1, title = "T", start = 0, end = 9, chatId = "Mara - 1"), SummaryOptionDto(uid = 2, level = 1, madeFrom = 4)),
                minimums = listOf(5, 5, 5, 5, 5, 5)
            ),
            BridgeMessageParser.parse(
                """{"v":1,"type":"summarySources","requestId":"r","ok":true,"checked":true,"book":"Harbor","minimums":[5,5,5,5,5,5],""" +
                    """"sources":[{"uid":1,"title":"T","start":0,"end":9,"chatId":"Mara - 1"},{"uid":2,"level":1,"madeFrom":4}]}"""
            )
        )
        assertEquals(
            BridgeMessage.SummaryStarted("r", ok = false, error = "changed"),
            BridgeMessageParser.parse("""{"v":1,"type":"summaryStarted","requestId":"r","ok":false,"error":"changed"}""")
        )
        assertEquals(BridgeMessage.SummaryFailed("r"), BridgeMessageParser.parse("""{"v":1,"type":"summaryFailed","requestId":"r"}"""))
        assertEquals(BridgeMessage.PopupWaiting(waiting = true), BridgeMessageParser.parse("""{"v":1,"type":"popupWaiting","waiting":true}"""))
    }
}
