package com.tiffles.travelingtavern.domain.model.pictures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureSettingsTest {

    private fun profile(id: String, name: String = id) =
        PictureProfile(id, name, PictureService.OpenRouter, PictureModel("m", "M", takesPortrait = true))

    private fun settings(vararg ids: String, default: String? = null) = PictureSettings(profiles = ids.map { profile(it) }, defaultId = default)

    private fun named(vararg names: String) = PictureSettings(profiles = names.map { profile(it) })

    @Test
    fun `when the default profile is deleted, the next one in the list becomes the default`() {
        val three = settings("a", "b", "c", default = "b")
        assertEquals("c", three.defaultAfterDeleting("b"))
        assertEquals("b", three.defaultAfterDeleting("a"))
        assertEquals("a", three.copy(defaultId = "c").defaultAfterDeleting("c"))
        assertNull(settings("a", default = "a").defaultAfterDeleting("a"))
    }

    @Test
    fun `a copy's name gets the next free number`() {
        assertEquals("Fast", named("Good").freeName("Fast"))
        assertEquals("Fast 2", named("Fast").freeName("Fast"))
        assertEquals("Fast 3", named("Fast", "fast 2").freeName("Fast"))
        assertEquals("Fast 3", named("Fast", "Fast 2").freeName("Fast 2"))
        assertEquals("Seedream 5", named("Seedream 4").freeName("Seedream 4"))
        assertEquals("OpenRouter 2", named("OpenRouter").freeName("OpenRouter"))
        assertEquals("2 2", named("2").freeName("2"))
    }

    @Test
    fun `a name is taken when another profile has it, whatever the capitals and spaces`() {
        val two = named("Fast", "Good")
        assertTrue(two.isNameTaken(" fast ", "Good"))
        assertFalse(two.isNameTaken("Fast", "Fast"))
        assertFalse(two.isNameTaken("Faster", "Good"))
    }

    @Test
    fun `there can be twenty profiles at most`() {
        assertTrue(settings(*Array(19) { "p$it" }).hasRoom)
        assertFalse(settings(*Array(20) { "p$it" }).hasRoom)
    }
}
