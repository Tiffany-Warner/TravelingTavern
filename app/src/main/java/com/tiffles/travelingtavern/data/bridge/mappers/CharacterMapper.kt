package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.CharacterDto
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterField
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.characters.ExampleChats
import com.tiffles.travelingtavern.domain.model.characters.ReminderFrom
import java.time.Instant

internal fun CharacterDto.toDomain() = CharacterSummary(
    id = id,
    name = name,
    avatarUrl = avatarUrl,
    portraitUrl = fullAvatarUrl ?: avatarUrl,
    lastChatAt = lastChatAt?.let(Instant::ofEpochMilli),
    hasGreeting = hasGreeting
)

/**
 * A card without a reminder depth gets the default, the number SillyTavern uses then. Empty greetings
 * are left out, so they are numbered as the user sees them.
 */
internal fun BridgeMessage.CharacterCard.toDomain() = CharacterCard(
    name = name,
    description = description,
    firstMessage = firstMessage,
    scenario = scenario,
    personality = personality,
    reminder = reminder,
    reminderDepth = reminderDepth.ifEmpty { CharacterCard.DEFAULT_REMINDER_DEPTH.toString() },
    reminderFrom = ReminderFrom.of(reminderFrom),
    startInstructions = startInstructions,
    endInstructions = endInstructions,
    notes = notes,
    tags = tags,
    madeBy = madeBy,
    version = version,
    exampleChats = ExampleChats.split(exampleChats),
    otherGreetings = otherGreetings?.filter { it.isNotBlank() },
    lorebookEntries = lorebookEntries
)

/** Field values by the page's name for each field (`characterFieldArgs` in `st-selectors.js`). */
internal fun Map<CharacterField, String>.toBridgeFields(): Map<String, String> = mapKeys { (field, _) -> field.bridgeName }

internal val CharacterField.bridgeName: String
    get() = when (this) {
        CharacterField.Name -> "name"
        CharacterField.Description -> "description"
        CharacterField.FirstMessage -> "firstMessage"
        CharacterField.Scenario -> "scenario"
        CharacterField.Personality -> "personality"
        CharacterField.Reminder -> "reminder"
        CharacterField.ReminderDepth -> "reminderDepth"
        CharacterField.ReminderRole -> "reminderFrom"
        CharacterField.StartInstructions -> "startInstructions"
        CharacterField.EndInstructions -> "endInstructions"
        CharacterField.Notes -> "notes"
        CharacterField.Tags -> "tags"
        CharacterField.MadeBy -> "madeBy"
        CharacterField.Version -> "version"
        CharacterField.Examples -> "exampleChats"
    }
