package com.tiffles.travelingtavern.domain.model.presets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PresetNamesTest {

    private val names = listOf("Default", "Évening", "Short")

    @Test
    fun `a new name is free, taken or empty, whatever the capital letters`() {
        assertNull(PresetNames.check("Story", names))
        assertNull(PresetNames.check("Evening", names))
        assertEquals(PresetNameError.Taken, PresetNames.check(" DEFAULT ", names))
        assertEquals(PresetNameError.Taken, PresetNames.check("éVENING", names))
        assertEquals(PresetNameError.Empty, PresetNames.check("  ", names))
    }

    @Test
    fun `a rename keeps its name or changes more than capital letters or accents`() {
        assertNull(PresetNames.check("Évening", names, renaming = "Évening"))
        assertNull(PresetNames.check("Evenings", names, renaming = "Évening"))
        listOf("évening", "Evening", "E\u0301vening ").forEach {
            assertEquals(it, PresetNameError.OnlyCaseOrAccents, PresetNames.check(it + "", names, renaming = "Évening"))
        }
        assertEquals(PresetNameError.Taken, PresetNames.check("short", names, renaming = "Évening"))
    }

    @Test
    fun `a name is cut at 100 characters, never through an emoji`() {
        assertEquals("a".repeat(100), PresetNames.limit("a".repeat(120)))
        assertEquals("a".repeat(99), PresetNames.limit("a".repeat(99) + "😀"))
        assertEquals("a".repeat(98) + "😀", PresetNames.limit("a".repeat(98) + "😀b"))
    }

    @Test
    fun `no name in the log`() = assertFalse("Short" in Presets(names, "Short").toString())
}
