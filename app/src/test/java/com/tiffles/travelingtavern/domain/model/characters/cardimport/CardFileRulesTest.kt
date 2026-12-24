package com.tiffles.travelingtavern.domain.model.characters.cardimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardFileRulesTest {

    @Test
    fun `the type is the extension in lower case`() {
        listOf(
            "Ash.png" to "png", "ASH.PNG" to "png", "a.b.Json" to "json", "x.yaml" to "yaml",
            "x.yml" to "yml", "x.charx" to "charx", "x.byaf" to "byaf", "Ash.png " to "png"
        ).forEach { (name, type) -> assertEquals(name, type, CardFileRules.typeOf(name)) }
    }

    @Test
    fun `other files and names without an extension have no type`() {
        listOf("Ash.jpg", "Ash.webp", "note.txt", "png", "Ash", "", "Ash.", "Ash.png.zip").forEach { name ->
            assertNull(name, CardFileRules.typeOf(name))
        }
    }
}
