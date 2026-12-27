package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.presets.PresetAdd
import com.tiffles.travelingtavern.domain.model.presets.PresetFile
import com.tiffles.travelingtavern.domain.model.presets.PresetFileResult

/** Brings a preset file from the phone into SillyTavern. Always adds, never replaces. Nothing about the file is logged. */
interface PresetImportRepository {

    /** Reads the file behind [uri] (a content URI) and checks what it is. Nothing goes to SillyTavern. */
    suspend fun read(uri: String): PresetFileResult

    /**
     * Adds [file] as a preset called [name], or that with a number when it is taken by now, without using it. What
     * counts as connection (API, model, address, key) is taken out first. [useRules]: whether its text rules may run.
     *
     * It is sent once, 2 minutes at most; without an answer, SillyTavern's list before and after tells. Cancelling
     * stops the request; a preset that had already landed then shows in the list, with its rules off.
     */
    suspend fun add(file: PresetFile, name: String, useRules: Boolean): PresetAdd
}
