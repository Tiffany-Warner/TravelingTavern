package com.tiffles.travelingtavern.domain.model.memorybooks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileRulesTest {

    private fun profile(index: Int, name: String, builtin: Boolean = false) = MemoryBooksProfile(
        index = index, key = "k$index", name = name, connection = ProfileConnection.Custom, model = null,
        temperature = null, prompt = null, builtin = builtin, oldCustomPrompt = false, lock = null
    )

    private val profiles = listOf(profile(0, "Current SillyTavern Settings", builtin = true), profile(1, "Main"), profile(2, "Main (1)"))

    @Test
    fun `neither the built-in nor the last profile can be deleted`() {
        assertFalse(ProfileRules.canDelete(profiles[0], profiles))
        assertTrue(ProfileRules.canDelete(profiles[1], profiles))
        assertFalse(ProfileRules.canDelete(profiles[1], listOf(profiles[1])))
    }

    @Test
    fun `a new profile's name drops characters that Memory Books doesn't allow, and gets a number when taken`() {
        assertEquals("New profile", ProfileRules.newName("New profile", profiles))
        assertEquals("Main (2)", ProfileRules.newName("Main", profiles))
        assertEquals("Mainstay", ProfileRules.newName(" Main<st>ay? ", profiles))
        assertEquals("", ProfileRules.newName(" /:* ", profiles))
    }
}
