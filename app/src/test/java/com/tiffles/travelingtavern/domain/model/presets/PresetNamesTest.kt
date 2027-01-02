package com.tiffles.travelingtavern.domain.model.presets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PresetNamesTest {

    private val names = listOf("Default", "Évening", "Short")

    @Test
    fun `a new name that is empty or already taken is refused, whatever the capitals`() {
        assertNull(PresetNames.check("Story", names))
        assertNull(PresetNames.check("Evening", names))
        assertEquals(PresetNameError.Taken, PresetNames.check(" DEFAULT ", names))
        assertEquals(PresetNameError.Taken, PresetNames.check("éVENING", names))
        assertEquals(PresetNameError.Empty, PresetNames.check("  ", names))
    }

    @Test
    fun `a rename that changes only capitals or accents is refused`() {
        assertNull(PresetNames.check("Évening", names, renaming = "Évening"))
        assertNull(PresetNames.check("Evenings", names, renaming = "Évening"))
        listOf("évening", "Evening", "E\u0301vening ").forEach {
            assertEquals(it, PresetNameError.OnlyCaseOrAccents, PresetNames.check(it + "", names, renaming = "Évening"))
        }
        assertEquals(PresetNameError.Taken, PresetNames.check("short", names, renaming = "Évening"))
    }

    @Test
    fun `a name is cut at 100 characters without splitting an emoji`() {
        assertEquals("a".repeat(100), PresetNames.limit("a".repeat(120)))
        assertEquals("a".repeat(99), PresetNames.limit("a".repeat(99) + "😀"))
        assertEquals("a".repeat(98) + "😀", PresetNames.limit("a".repeat(98) + "😀b"))
    }

    @Test
    fun `the suggested name is the file's, with a number when it is taken`() {
        fun suggest(file: String, names: List<String> = this.names) = PresetNames.suggest(file, names, "Imported preset")
        assertEquals("Story v1.2", suggest("Story v1.2.JSON"))
        assertEquals("No ending", suggest("No ending"))
        assertEquals("default (2)", suggest("default.json"))
        assertEquals("default (3)", suggest("default.json", listOf("Default", "DEFAULT (2)")))
        assertEquals("ab", suggest("a/b?.json"))
        listOf(".json", "", "???.json", "con.json", " . .json").forEach { assertEquals(it, "Imported preset", suggest(it)) }
        assertEquals("Imported preset (2)", suggest(".json", listOf("imported preset")))
        val long = "a".repeat(120)
        assertEquals("a".repeat(100), suggest(long))
        assertEquals("a".repeat(96) + " (2)", suggest(long, listOf("a".repeat(100))))
    }

    @Test
    fun `a name is checked in the form SillyTavern would save it`() {
        assertEquals(PresetNameError.Taken, PresetNames.check("Short?", names))
        assertEquals(PresetNameError.Empty, PresetNames.check("***", names))
        assertEquals(PresetNameError.Empty, PresetNames.check("NUL.txt", names))
    }

    @Test
    fun `preset names never show in toString`() = assertFalse("Short" in Presets(names, "Short").toString())
}
