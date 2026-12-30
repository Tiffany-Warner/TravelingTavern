package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.expressions.ChatEmotion
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.byEmotion
import com.tiffles.travelingtavern.domain.model.expressions.emotionOf
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The pictures with the name of an emotion. [server]: SillyTavern's address. */
internal fun BridgeMessage.Expressions.toDomain(server: String): Map<Emotion, ExpressionPicture> =
    files.mapNotNull { file -> expressionUrl(server, file.path)?.let { file.path to it } }
        .byEmotion { (path, _) -> path.replace(FILE_DATE, "").substringAfterLast('/') }
        .mapValues { (_, files) -> ExpressionPicture(url = files.first().second, paths = files.map { it.first }) }

internal fun BridgeMessage.Emotion.toDomain() = ChatEmotion(chatFile, label?.let { emotionOf(it, score) })

/**
 * The address of the expression picture that SillyTavern lists as [path] (`/characters/<folder>/<file>?t=<file date>`); null for
 * anything else. Not encoded: 1.19.1 gives the folder as it was asked for, with signs that the one on the disk doesn't have, and
 * 1.20.1 writes `#` and `?` as `%23` and `%3F`. SillyTavern decodes an address twice, so a percent sign is encoded twice.
 */
internal fun expressionUrl(server: String, path: String): String? {
    val date = FILE_DATE.find(path)?.groupValues?.get(1)
    val parts = path.replace(FILE_DATE, "").removePrefix("/").split('/').map { part ->
        part.replace("%23", "#").replace("%3F", "", ignoreCase = true).replace(NOT_IN_A_NAME, "").trimEnd('.', ' ')
    }
    if (parts.size < 3 || parts[0] != "characters" || parts.any { it.isEmpty() }) return null
    val address = server.toHttpUrlOrNull()?.newBuilder() ?: return null
    parts.forEach { address.addPathSegment(it.replace("%", "%25")) }
    if (date != null) address.addQueryParameter("t", date)
    return address.build().toString()
}

private val FILE_DATE = Regex("""\?t=(\d+)$""")

/** What SillyTavern takes out of the name of a folder. */
private val NOT_IN_A_NAME = Regex("""[?<>\\:*|"\u0000-\u001f\u0080-\u009f]""")
