package com.tiffles.travelingtavern.domain.model.characters.cardimport

import java.util.Locale

/** Which files can be handed to SillyTavern's character import. */
object CardFileRules {

    /** The largest file the app hands over. */
    const val MAX_BYTES = 50L * 1024 * 1024

    /** A card that can bring expression pictures along. */
    const val CHARX = "charx"

    private val TYPES = setOf("png", "json", "yaml", "yml", CHARX, "byaf")

    /** The kind of card a file called [fileName] is, by its extension in lower case; null for one SillyTavern can't read. */
    fun typeOf(fileName: String): String? =
        fileName.trim().substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT).takeIf { it in TYPES }
}
