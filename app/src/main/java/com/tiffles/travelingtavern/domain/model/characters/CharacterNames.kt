package com.tiffles.travelingtavern.domain.model.characters

private val characterMarker = Regex("\\{\\{char\\}\\}|<BOT>|<CHAR>", RegexOption.IGNORE_CASE)
private val userMarker = Regex("\\{\\{user\\}\\}|<USER>", RegexOption.IGNORE_CASE)

/**
 * This text from a card with SillyTavern's markers for the two names filled in. Without a [user] that marker
 * stays: SillyTavern fills it in itself when it shows the message.
 */
fun String.withNames(character: String, user: String?): String =
    replace(characterMarker, Regex.escapeReplacement(character))
        .let { text -> if (user.isNullOrBlank()) text else text.replace(userMarker, Regex.escapeReplacement(user)) }
