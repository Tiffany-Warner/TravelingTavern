package com.tiffles.travelingtavern.data.media

import java.io.ByteArrayOutputStream

/** What reading a picked file as a whole came to. */
internal sealed interface WholeFile {
    class Read(val name: String, val content: ByteArray) : WholeFile
    data object TooBig : WholeFile
    data object Unreadable : WholeFile
}

/** Reads the file behind [uri], [maxBytes] at most. */
internal suspend fun CardFileReader.readWhole(uri: String, maxBytes: Long): WholeFile {
    val file = describe(uri) ?: return WholeFile.Unreadable
    if ((file.size ?: 0) > maxBytes) return WholeFile.TooBig
    val content = ByteArrayOutputStream()
    // Counted here too: not every app that offers files knows the size beforehand.
    val isRead = read(uri, READ_BYTES) { piece ->
        content.write(piece)
        content.size() <= maxBytes
    }
    return when {
        !isRead -> WholeFile.Unreadable
        content.size() > maxBytes -> WholeFile.TooBig
        else -> WholeFile.Read(file.name, content.toByteArray())
    }
}

private const val READ_BYTES = 384 * 1024
