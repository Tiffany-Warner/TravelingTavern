package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookAdd
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFileResult

/** Brings a lorebook file from the phone into SillyTavern. Always adds, never replaces. Nothing about the file is logged. */
interface LorebookImportRepository {

    /** Reads the file behind [uri] (a content URI) and checks what it is. Nothing goes to SillyTavern. */
    suspend fun read(uri: String): LorebookFileResult

    /**
     * Adds [file] as a lorebook called [name], or that with a number when it is taken by now. Nothing is turned on or
     * tied to a character.
     *
     * It is sent once, 2 minutes at most; without an answer, SillyTavern's list tells. Cancelling stops the waiting; a
     * lorebook that lands all the same then shows in the list.
     */
    suspend fun add(file: LorebookFile, name: String): LorebookAdd
}
