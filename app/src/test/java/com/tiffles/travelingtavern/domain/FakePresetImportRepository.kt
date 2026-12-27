package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.presets.PresetAdd
import com.tiffles.travelingtavern.domain.model.presets.PresetFile
import com.tiffles.travelingtavern.domain.model.presets.PresetFileResult
import com.tiffles.travelingtavern.domain.model.presets.PresetImportFailure
import com.tiffles.travelingtavern.domain.repository.PresetImportRepository
import kotlinx.coroutines.CompletableDeferred

/** [PresetImportRepository] without a page: tests decide what a file is and how adding it ends. */
class FakePresetImportRepository : PresetImportRepository {
    var readAnswer: CompletableDeferred<PresetFileResult> = CompletableDeferred(PresetFileResult.Failed(PresetImportFailure.Unreadable))
    val adds = mutableListOf<Pair<String, Boolean>>()
    var addAnswer: CompletableDeferred<PresetAdd> = CompletableDeferred(PresetAdd.Refused)

    override suspend fun read(uri: String): PresetFileResult = readAnswer.await()

    override suspend fun add(file: PresetFile, name: String, useRules: Boolean): PresetAdd {
        adds += name to useRules
        return addAnswer.await()
    }
}
