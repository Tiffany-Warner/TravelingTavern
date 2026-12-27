package com.tiffles.travelingtavern.data.media

/** What the phone knows about a picked file before reading it. [size] is null when the file's app doesn't say. */
data class CardFile(val name: String, val size: Long?)

/** Reads a picked file, a character card, a preset or a lorebook, as it is. */
interface CardFileReader {

    /** The file's name and size, or null when it can't be opened. */
    suspend fun describe(uri: String): CardFile?

    /**
     * Reads the file from start to end and gives [onPiece] its bytes, [pieceSize] at a time (the last piece
     * may be shorter) and never the whole file at once. Stops early when [onPiece] returns false.
     *
     * @return false when the file couldn't be opened or read to its end.
     */
    suspend fun read(uri: String, pieceSize: Int, onPiece: suspend (ByteArray) -> Boolean): Boolean
}
