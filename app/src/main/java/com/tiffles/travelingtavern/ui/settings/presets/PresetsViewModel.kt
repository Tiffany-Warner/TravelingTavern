package com.tiffles.travelingtavern.ui.settings.presets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.presets.PresetNames
import com.tiffles.travelingtavern.domain.model.presets.PresetRename
import com.tiffles.travelingtavern.domain.model.presets.PresetSwitch
import com.tiffles.travelingtavern.domain.model.presets.Presets
import com.tiffles.travelingtavern.domain.model.presets.UnsavedChanges
import com.tiffles.travelingtavern.domain.repository.PresetRepository
import com.tiffles.travelingtavern.domain.usecase.presets.IsGeneratingUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** What the screen itself knows. [notRead]: SillyTavern didn't say in time which presets there are. */
internal data class PresetsLocalState(
    val notRead: Boolean = false,
    val switchingTo: String? = null,
    val unsaved: UnsavedSheet? = null,
    val renaming: RenameDialog? = null
)

/**
 * Presets: SillyTavern's Chat Completion presets, one tap to use one. The mark is always what SillyTavern
 * reports, never what was tapped.
 */
@HiltViewModel
class PresetsViewModel @Inject constructor(
    private val repository: PresetRepository,
    isGenerating: IsGeneratingUseCase
) : ViewModel() {

    private val local = MutableStateFlow(PresetsLocalState())

    // A channel: a notice sent while the screen isn't collecting (a rotation) waits for it.
    private val _notices = Channel<PresetsNotice>(Channel.BUFFERED)
    val notices: Flow<PresetsNotice> = _notices.receiveAsFlow()

    val uiState: StateFlow<PresetsUiState> =
        combine(repository.pageState, repository.presets, isGenerating(), local, ::presetsUiState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), PresetsUiState.Loading)

    init {
        read()
        viewModelScope.launch {
            combine(repository.pageState, repository.presets, ::Pair).collect { (page, presets) ->
                local.update { it.fitting(page, presets) }
            }
        }
    }

    /** Loads the page again when it failed. Asks for the list again when that didn't come. */
    fun retry() {
        if (local.value.notRead) read()
        viewModelScope.launch { if (repository.pageState.first() is PageState.Error) repository.retry() }
    }

    private fun read() {
        local.update { it.copy(notRead = false) }
        viewModelScope.launch {
            val isRead = repository.refresh()
            local.update { it.copy(notRead = !isRead) }
        }
    }

    /** A tap on the one in use does nothing: SillyTavern would throw away unsaved changes to it. */
    fun use(name: String) {
        val content = content()?.takeIf { it.canChange && it.selected != name } ?: return
        if (name in content.names) switchTo(name, changes = null)
    }

    fun saveCopyAndSwitch() {
        val sheet = openSheet() ?: return
        local.update { it.copy(unsaved = sheet.copy(isSavingCopy = true, copyFailed = false)) }
        switchTo(sheet.target, UnsavedChanges.SaveCopy)
    }

    fun switchWithoutSaving() {
        val sheet = openSheet() ?: return
        local.update { it.copy(unsaved = null) }
        switchTo(sheet.target, UnsavedChanges.Drop)
    }

    /** Closes the sheet. A copy that is being saved goes on, and the switch with it. */
    fun dismissUnsaved() = local.update { it.copy(unsaved = null) }

    private fun openSheet(): UnsavedSheet? = content()?.takeIf { it.canChange }?.unsaved

    private fun switchTo(name: String, changes: UnsavedChanges?) {
        if (local.value.switchingTo != null) return
        local.update { it.copy(switchingTo = name) }
        viewModelScope.launch {
            val outcome = repository.use(name, changes)
            val hadSheet = local.value.unsaved != null
            local.update { it.afterSwitch(name, outcome) }
            when (outcome) {
                PresetSwitch.Failed -> _notices.send(PresetsNotice.SwitchFailed)
                PresetSwitch.CopyFailed -> if (!hadSheet) _notices.send(PresetsNotice.CopyFailed)
                PresetSwitch.Done, PresetSwitch.HasUnsavedChanges, PresetSwitch.Refused -> Unit
            }
        }
    }

    fun startRename(name: String) {
        if (content()?.canChange == true) local.update { it.copy(renaming = RenameDialog(preset = name)) }
    }

    fun setName(name: String) = local.update { state ->
        val dialog = state.renaming?.takeIf { !it.isSaving } ?: return@update state
        state.copy(renaming = dialog.copy(name = PresetNames.limit(name), refusal = null, failed = false))
    }

    fun dismissRename() = local.update { if (it.renaming?.isSaving == true) it else it.copy(renaming = null) }

    fun saveName() {
        val dialog = content()?.takeIf { it.canSaveName }?.renaming ?: return
        if (local.value.renaming?.isSaving != false) return
        local.update { it.copy(renaming = dialog.copy(isSaving = true, failed = false)) }
        viewModelScope.launch {
            val outcome = repository.rename(dialog.preset, dialog.name.trim())
            local.update { it.copy(renaming = dialog.after(outcome)) }
            when (outcome) {
                PresetRename.BothThere -> _notices.send(PresetsNotice.BothThere)
                PresetRename.Unknown -> _notices.send(PresetsNotice.NoAnswer)
                else -> Unit
            }
        }
    }

    private fun content(): PresetsUiState.Content? = uiState.value as? PresetsUiState.Content

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}

/** The sheet and the dialog close when what they are about is gone, and the sheet also when the page loads again. */
private fun PresetsLocalState.fitting(page: PageState, presets: Presets?): PresetsLocalState {
    val names = presets?.takeIf { it.isChatCompletion }?.names.orEmpty()
    val fitsSheet = page == PageState.Ready && unsaved?.target in names && unsaved?.target != presets?.selected
    return copy(
        notRead = notRead && presets == null,
        unsaved = unsaved?.takeIf { it.isSavingCopy || fitsSheet },
        // Its own rename takes the old name away before the answer comes.
        renaming = renaming?.takeIf { it.isSaving || it.preset in names }
    )
}

private fun PresetsLocalState.afterSwitch(name: String, outcome: PresetSwitch) = copy(
    switchingTo = null,
    unsaved = when (outcome) {
        PresetSwitch.HasUnsavedChanges -> UnsavedSheet(target = name)
        PresetSwitch.CopyFailed -> unsaved?.copy(isSavingCopy = false, copyFailed = true)
        PresetSwitch.Done, PresetSwitch.Failed, PresetSwitch.Refused -> null
    }
)

/** The dialog after [outcome], null when it closes. */
private fun RenameDialog.after(outcome: PresetRename): RenameDialog? = when (outcome) {
    is PresetRename.NameRefused -> copy(isSaving = false, refusal = outcome.error)
    PresetRename.Failed -> copy(isSaving = false, failed = true)
    PresetRename.Refused -> copy(isSaving = false)
    PresetRename.Done, PresetRename.BothThere, PresetRename.Unknown -> null
}

internal fun presetsUiState(
    page: PageState,
    presets: Presets?,
    generating: Boolean,
    local: PresetsLocalState
): PresetsUiState = when {
    page is PageState.Error -> PresetsUiState.Error(page.error)
    presets == null -> if (local.notRead && page == PageState.Ready) PresetsUiState.Error(PageError.Unreachable) else PresetsUiState.Loading
    !presets.isChatCompletion -> PresetsUiState.OtherApi(presets.apiName)
    else -> PresetsUiState.Content(presets.names, presets.selected, local.switchingTo, generating, local.unsaved, local.renaming)
}
