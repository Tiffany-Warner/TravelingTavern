package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeMessageParser
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MemoryQuestionMapperTest {

    private val chat = MemoryChat("Mara.png", "Mara - 1", "Mara")

    private fun question(kind: String, fields: String = ""): MemoryQuestion? {
        val raw = """{"v":1,"type":"memoryQuestion","id":3,"chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"},"kind":"$kind"$fields}"""
        return (BridgeMessageParser.parse(raw) as BridgeMessage.MemoryQuestion).toDomain(id = 7)
    }

    @Test
    fun `each kind of question is read with what it asks about`() {
        assertEquals(
            MemoryQuestion.NeedsLorebook(7, chat, missingBook = null, messages = 1..50, isManual = true),
            question("needsLorebook", ""","manual":true,"start":1,"end":50""")
        )
        assertEquals(
            MemoryQuestion.NeedsLorebook(7, chat, missingBook = "Harbor", messages = null, isManual = false),
            question("needsLorebook", ""","book":"Harbor"""")
        )
        assertEquals(
            MemoryQuestion.ConfirmMemory(7, chat, 0..9, isLong = true, tokens = 42000, profile = "Main", isWaiting = true),
            question("confirmMemory", ""","waits":true,"start":0,"end":9,"isLong":true,"tokens":42000,"profile":"Main"""")
        )
        assertEquals(MemoryQuestion.SuggestSummary(7, chat, SummaryKind.Chapter, 5), question("suggestSummary", ""","tier":2,"count":5"""))
        assertEquals(MemoryQuestion.ProgressPending(7, chat, 1..50, 51), question("progressPending", ""","start":1,"end":50,"next":51"""))
        assertEquals(
            MemoryQuestion.UnfinishedSummary(7, chat, SummaryKind.Arc, "Act one", "Harbor", isUnsure = true),
            question("unfinishedSummary", ""","tier":1,"book":"Harbor","title":"Act one","unsure":true""")
        )
        assertEquals(MemoryQuestion.RollBackMemories(7, chat, 2), question("rollBackMemories", ""","count":2"""))
        assertEquals(MemoryQuestion.RollBackSummaries(7, chat, listOf("A")), question("rollBackSummaries", ""","titles":["A"]"""))
    }

    @Test
    fun `a question of an unknown kind, or with parts missing, is ignored`() {
        assertNull(question("somethingNew"))
        assertNull(question("confirmMemory"))
        assertNull(question("confirmMemory", ""","start":9,"end":2"""))
        assertNull(question("suggestSummary", ""","tier":99,"count":5"""))
        assertNull(question("suggestSummary", ""","tier":1"""))
        assertNull(question("progressPending", ""","start":1,"end":50"""))
        assertNull(question("unfinishedSummary", ""","tier":1,"title":"Act one""""))
        assertNull(question("rollBackMemories"))
    }
}
