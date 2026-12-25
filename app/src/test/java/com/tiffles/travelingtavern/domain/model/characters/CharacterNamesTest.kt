package com.tiffles.travelingtavern.domain.model.characters

import org.junit.Assert.assertEquals
import org.junit.Test

class CharacterNamesTest {

    @Test
    fun `both names are filled in, in any case and in the old markers`() {
        assertEquals("Mara waves at Kim. Mara! Kim!", "{{char}} waves at {{User}}. <BOT>! <USER>!".withNames("Mara", "Kim"))
    }

    @Test
    fun `without a user name that marker stays`() {
        assertEquals("Mara waves at {{user}}.", "{{char}} waves at {{user}}.".withNames("Mara", null))
    }

    @Test
    fun `a name with a dollar sign goes in as it is`() {
        assertEquals("A\$AP \\1", "{{char}} {{user}}".withNames("A\$AP", "\\1"))
    }
}
