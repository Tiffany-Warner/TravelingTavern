package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.presets.PresetRename
import com.tiffles.travelingtavern.domain.model.presets.PresetSwitch
import com.tiffles.travelingtavern.domain.model.presets.Presets
import com.tiffles.travelingtavern.domain.model.presets.UnsavedChanges
import com.tiffles.travelingtavern.domain.repository.PresetRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [PresetRepository]: tests set what SillyTavern has and decide each answer. */
class FakePresetRepository : PresetRepository {
    override val presets = MutableStateFlow<Presets?>(null)
    override val pageState = MutableStateFlow<PageState>(PageState.Ready)

    var refreshAnswer: CompletableDeferred<Boolean> = CompletableDeferred(true)
    var refreshCount = 0
    var retryCount = 0
    val switches = mutableListOf<Pair<String, UnsavedChanges?>>()
    var switchAnswer: CompletableDeferred<PresetSwitch> = CompletableDeferred(PresetSwitch.Done)
    val renames = mutableListOf<Pair<String, String>>()
    var renameAnswer: CompletableDeferred<PresetRename> = CompletableDeferred(PresetRename.Done)

    override fun retry() {
        retryCount++
    }

    override suspend fun refresh(): Boolean {
        refreshCount++
        return refreshAnswer.await()
    }

    override suspend fun use(name: String, changes: UnsavedChanges?): PresetSwitch {
        switches += name to changes
        return switchAnswer.await()
    }

    override suspend fun rename(name: String, newName: String): PresetRename {
        renames += name to newName
        return renameAnswer.await()
    }
}
