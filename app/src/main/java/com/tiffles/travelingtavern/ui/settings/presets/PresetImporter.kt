package com.tiffles.travelingtavern.ui.settings.presets

import com.tiffles.travelingtavern.domain.model.presets.PresetAdd
import com.tiffles.travelingtavern.domain.model.presets.PresetFile
import com.tiffles.travelingtavern.domain.model.presets.PresetFileResult
import com.tiffles.travelingtavern.domain.model.presets.PresetImportFailure
import com.tiffles.travelingtavern.domain.model.presets.PresetNames
import com.tiffles.travelingtavern.domain.repository.PresetImportRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where an import is. */
sealed interface ImportStep {
    /** The phone reads the file; nothing is open yet. */
    data object Opening : ImportStep

    /**
     * The sheet that asks for the [name] and, when the file has text rules, whether to use them. [showsRules]: what
     * they do is open in its place.
     */
    data class Naming(
        val file: PresetFile,
        val name: String,
        val useRules: Boolean = false,
        val showsRules: Boolean = false
    ) : ImportStep

    data object Adding : ImportStep
    data class Failed(val failure: PresetImportFailure) : ImportStep
}

/** Where a [PresetImporter] keeps its step and finds the list: the screen's ViewModel. */
interface ImportHost {
    val importStep: ImportStep?

    fun updateImport(change: (ImportStep?) -> ImportStep?)

    /** The names in SillyTavern's list, once they are known. */
    suspend fun presetNames(): List<String>

    /** Preset [name] is there now. [use]: the user wants it used too. */
    suspend fun onAdded(name: String, use: Boolean)
}

/** Import a preset for the screen in [host]: one file at a time, sent once for each tap. Main thread only. */
class PresetImporter(
    private val repository: PresetImportRepository,
    private val scope: CoroutineScope,
    private val host: ImportHost
) {
    private var job: Job? = null

    /** The user picked the file behind [uri]. [fallbackName]: for a file whose own name can't be used. */
    fun open(uri: String, fallbackName: String) {
        if (host.importStep is ImportStep.Opening || host.importStep is ImportStep.Adding) return
        host.updateImport { ImportStep.Opening }
        job = scope.launch {
            val step = when (val result = repository.read(uri)) {
                is PresetFileResult.Read ->
                    ImportStep.Naming(result.file, PresetNames.suggest(result.file.fileName, host.presetNames(), fallbackName))
                is PresetFileResult.Failed -> ImportStep.Failed(result.failure)
            }
            host.updateImport { step }
        }
    }

    fun setName(name: String) = updateNaming { it.copy(name = PresetNames.limit(name)) }

    fun setUseRules(on: Boolean) = updateNaming { it.copy(useRules = on) }

    fun showRules(show: Boolean) = updateNaming { it.copy(showsRules = show) }

    fun add(use: Boolean) {
        val asked = host.importStep as? ImportStep.Naming ?: return
        host.updateImport { ImportStep.Adding }
        job = scope.launch {
            val result = repository.add(asked.file, asked.name.trim(), asked.useRules)
            host.updateImport { (result as? PresetAdd.Failed)?.let { ImportStep.Failed(it.failure) } }
            if (result is PresetAdd.Added) host.onAdded(result.name, use)
        }
    }

    /** Closes the sheet and stops what is on its way. */
    fun close() {
        job?.cancel()
        host.updateImport { null }
    }

    private fun updateNaming(change: (ImportStep.Naming) -> ImportStep.Naming) =
        host.updateImport { step -> (step as? ImportStep.Naming)?.let(change) ?: step }
}
