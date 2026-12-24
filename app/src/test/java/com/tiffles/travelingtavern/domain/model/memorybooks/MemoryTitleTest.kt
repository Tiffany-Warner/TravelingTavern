package com.tiffles.travelingtavern.domain.model.memorybooks

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryTitleTest {

    @Test
    fun `memory titles keep Memory Books' number prefix exactly`() {
        assertEquals(MemoryTitle("004 - ", "Sea Chest Expedition", "", 4), MemoryTitle.parse("004 - Sea Chest Expedition", MemoryKind.Memory))
        assertEquals(MemoryTitle("[012] - ", "The keeper", "", 12), MemoryTitle.parse("[012] - The keeper", MemoryKind.Memory))
        assertEquals(MemoryTitle("#7: ", "Rain", "", 7), MemoryTitle.parse("#7: Rain", MemoryKind.Memory))
        assertEquals(MemoryTitle("(3) ", "Tide", "", 3), MemoryTitle.parse("(3) Tide", MemoryKind.Memory))
    }

    @Test
    fun `a title without a number is all text`() {
        assertEquals(MemoryTitle("", "Just a title", "", null), MemoryTitle.parse("Just a title", MemoryKind.Memory))
    }

    @Test
    fun `summaries, trackers and clips`() {
        assertEquals(MemoryTitle("[ARC 001] - ", "Harbor City", "", 1), MemoryTitle.parse("[ARC 001] - Harbor City", MemoryKind.Summary))
        assertEquals(MemoryTitle("", "Plot points", " (STMB SidePrompt)", null), MemoryTitle.parse("Plot points (STMB SidePrompt)", MemoryKind.Tracker))
        assertEquals(MemoryTitle("", "The wet map", " [STMB Clip]", null), MemoryTitle.parse("The wet map [STMB Clip]", MemoryKind.Clip))
    }

    @Test
    fun `withText puts Memory Books' parts back around the edited words`() {
        val title = MemoryTitle.parse("[012] - The keeper", MemoryKind.Memory)
        assertEquals("[012] - The keeper's warning", title.withText("The keeper's warning"))
        assertEquals("Plot (STMB SidePrompt)", MemoryTitle.parse("Old (STMB SidePrompt)", MemoryKind.Tracker).withText("Plot"))
    }
}
