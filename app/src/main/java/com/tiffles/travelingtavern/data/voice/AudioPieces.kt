package com.tiffles.travelingtavern.data.voice

import java.io.File
import java.util.Base64

/** What one call to the page can carry. */
internal const val PIECE_BYTES = 256 * 1024

/** Hands this file to [give] in Base64-encoded pieces, one after the other; false when it is empty or a piece wasn't taken. */
internal suspend fun File.giveInPieces(give: suspend (index: Int, base64: String) -> Boolean): Boolean {
    val bytes = readBytes()
    (bytes.indices step PIECE_BYTES).forEachIndexed { index, from ->
        val piece = bytes.copyOfRange(from, minOf(from + PIECE_BYTES, bytes.size))
        if (!give(index, Base64.getEncoder().encodeToString(piece))) return false
    }
    return bytes.isNotEmpty()
}
