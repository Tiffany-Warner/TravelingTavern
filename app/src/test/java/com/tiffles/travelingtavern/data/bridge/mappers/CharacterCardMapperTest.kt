package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeMessageParser
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterField
import com.tiffles.travelingtavern.domain.model.characters.ReminderFrom
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class CharacterCardMapperTest {

    @Test
    fun `a card without the newer fields gets empty text and SillyTavern's reminder defaults`() {
        val card = BridgeMessage.CharacterCard(requestId = "c1", ok = true, name = "Ash", description = "A ranger.").toDomain()

        assertEquals(CharacterCard(name = "Ash", description = "A ranger.", otherGreetings = null), card)
        assertEquals("4", card.reminderDepth)
        assertEquals(ReminderFrom.Note, card.reminderFrom)
    }

    @Test
    fun `each field the page sends lands in its own place`() {
        val message = BridgeMessageParser.parse(
            """{"v":1,"type":"characterCard","requestId":"c1","ok":true,"name":"n","description":"d","firstMessage":"f",""" +
                """"scenario":"s","personality":"p","reminder":"r","reminderDepth":"7","reminderFrom":"assistant",""" +
                """"startInstructions":"si","endInstructions":"ei","notes":"no","tags":"t","madeBy":"m","version":"v",""" +
                """"exampleChats":"<START>\na\n<START>\nb","otherGreetings":["g1"," ","g2"]}"""
        ) as BridgeMessage.CharacterCard

        assertEquals(
            CharacterCard(
                name = "n", description = "d", firstMessage = "f", scenario = "s", personality = "p", reminder = "r",
                reminderDepth = "7", reminderFrom = ReminderFrom.Character, startInstructions = "si", endInstructions = "ei",
                notes = "no", tags = "t", madeBy = "m", version = "v",
                exampleChats = listOf("a", "b"), otherGreetings = listOf("g1", "g2")
            ),
            message.toDomain()
        )
    }

    @Test
    fun `an unknown role counts as a note`() {
        val card = BridgeMessage.CharacterCard(requestId = "c1", ok = true, reminderFrom = "narrator", reminderDepth = "0").toDomain()

        assertEquals(ReminderFrom.Note, card.reminderFrom)
        assertEquals("0", card.reminderDepth)
    }

    @Test
    fun `every field goes out under a name the page knows`() {
        val selectors = File("src/main/assets/web/st-selectors.js").readText()
        val args = selectors.substringAfter("characterFieldArgs: Object.freeze({").substringBefore("})")
        val pageNames = Regex("""(\w+):\s*'""").findAll(args).map { it.groupValues[1] }.toSet()

        assertEquals(pageNames, CharacterField.entries.map { it.bridgeName }.toSet())
        assertEquals(pageNames, CharacterCard().allValues().toBridgeFields().keys)
    }
}
