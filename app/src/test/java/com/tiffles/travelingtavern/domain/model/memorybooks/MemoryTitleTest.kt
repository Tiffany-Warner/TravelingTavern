package com.tiffles.travelingtavern.domain.model.memorybooks

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryTitleTest {

    @Test
    fun `the number in front of a memory's title is kept apart exactly as written`() {
        assertEquals(MemoryTitle("004 - ", "Sea Chest Expedition", "", 4), MemoryTitle.parse("004 - Sea Chest Expedition", MemoryKind.Memory))
        assertEquals(MemoryTitle("[012] - ", "The keeper", "", 12), MemoryTitle.parse("[012] - The keeper", MemoryKind.Memory))
        assertEquals(MemoryTitle("#7: ", "Rain", "", 7), MemoryTitle.parse("#7: Rain", MemoryKind.Memory))
        assertEquals(MemoryTitle("(3) ", "Tide", "", 3), MemoryTitle.parse("(3) Tide", MemoryKind.Memory))
    }

    @Test
    fun `a title without a number is only text`() {
        assertEquals(MemoryTitle("", "Just a title", "", null), MemoryTitle.parse("Just a title", MemoryKind.Memory))
    }

    @Test
    fun `the titles of summaries, trackers and clips keep their own markings apart`() {
        assertEquals(MemoryTitle("[ARC 001] - ", "Harbor City", "", 1), MemoryTitle.parse("[ARC 001] - Harbor City", MemoryKind.Summary))
        assertEquals(MemoryTitle("", "Plot points", " (STMB SidePrompt)", null), MemoryTitle.parse("Plot points (STMB SidePrompt)", MemoryKind.Tracker))
        assertEquals(MemoryTitle("", "The wet map", " [STMB Clip]", null), MemoryTitle.parse("The wet map [STMB Clip]", MemoryKind.Clip))
    }

    @Test
    fun `an edited title gets Memory Books' number and markings back`() {
        val title = MemoryTitle.parse("[012] - The keeper", MemoryKind.Memory)
        assertEquals("[012] - The keeper's warning", title.withText("The keeper's warning"))
        assertEquals("Plot (STMB SidePrompt)", MemoryTitle.parse("Old (STMB SidePrompt)", MemoryKind.Tracker).withText("Plot"))
    }
}
