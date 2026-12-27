package com.tiffles.travelingtavern.ui.lorebooks

import com.tiffles.travelingtavern.domain.model.SavedNames
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookAdd
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFileResult
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookImportFailure
import com.tiffles.travelingtavern.domain.model.lorebooks.SuggestedLorebookName
import com.tiffles.travelingtavern.domain.repository.LorebookImportRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the sheet behind Lorebooks' + shows. */
sealed interface AddLorebookStep {
    /** Make a new one, or import one. */
    data object Choosing : AddLorebookStep

    /** The phone reads the file; nothing is open yet. */
    data object Opening : AddLorebookStep

    /** Asks for the [name]. [taken]: the lorebook that has the file's own name; null once the user changed the suggested one. */
    data class Naming(val file: LorebookFile, val name: String, val taken: String?) : AddLorebookStep

    data object Importing : AddLorebookStep
    data class Failed(val failure: LorebookImportFailure) : AddLorebookStep
}

/**
 * The + on Lorebooks and what follows from it for the screen's ViewModel: one file at a time, sent once for each tap.
 * [existingNames]: the lorebooks in the list. [onAdded]: the lorebook of that name is there now. Main thread only.
 */
class LorebookImporter(
    private val repository: LorebookImportRepository,
    private val scope: CoroutineScope,
    private val existingNames: () -> List<String>,
    private val onAdded: suspend (name: String) -> Unit
) {
    private val _step = MutableStateFlow<AddLorebookStep?>(null)

    /** Null while no sheet is open. */
    val step: StateFlow<AddLorebookStep?> = _step.asStateFlow()

    private var job: Job? = null

    fun choose() {
        if (_step.value == null) _step.value = AddLorebookStep.Choosing
    }

    /** The user picked the file behind [uri]. [fallbackName]: for a file whose own name can't be used. */
    fun open(uri: String, fallbackName: String) {
        if (_step.value == AddLorebookStep.Opening || _step.value == AddLorebookStep.Importing) return
        _step.value = AddLorebookStep.Opening
        job = scope.launch {
            _step.value = when (val result = repository.read(uri)) {
                is LorebookFileResult.Read -> {
                    val suggested = SuggestedLorebookName.of(result.file.name, existingNames(), fallbackName)
                    AddLorebookStep.Naming(result.file, suggested.name, suggested.taken)
                }
                is LorebookFileResult.Failed -> AddLorebookStep.Failed(result.failure)
            }
        }
    }

    fun setName(name: String) = _step.update { step ->
        if (step is AddLorebookStep.Naming && step.name != name) step.copy(name = SavedNames.limit(name), taken = null) else step
    }

    fun import() {
        val asked = _step.value as? AddLorebookStep.Naming ?: return
        _step.value = AddLorebookStep.Importing
        job = scope.launch {
            val result = repository.add(asked.file, asked.name.trim())
            _step.value = (result as? LorebookAdd.Failed)?.let { AddLorebookStep.Failed(it.failure) }
            if (result is LorebookAdd.Added) onAdded(result.name)
        }
    }

    /** Closes the sheet and stops what is on its way. */
    fun close() {
        job?.cancel()
        _step.value = null
    }
}
