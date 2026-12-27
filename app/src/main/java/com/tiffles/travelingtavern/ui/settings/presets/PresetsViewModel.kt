package com.tiffles.travelingtavern.ui.settings.presets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.presets.PresetNames
import com.tiffles.travelingtavern.domain.model.presets.PresetRename
import com.tiffles.travelingtavern.domain.model.presets.PresetSwitch
import com.tiffles.travelingtavern.domain.model.presets.Presets
import com.tiffles.travelingtavern.domain.model.presets.SavedRules
import com.tiffles.travelingtavern.domain.model.presets.UnsavedChanges
import com.tiffles.travelingtavern.domain.repository.PresetImportRepository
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * What the screen itself knows. [notRead]: SillyTavern didn't say in time which presets there are. [justAdded]: the
 * import whose switch isn't over. [savedRules]: the preset whose text rules are open. [isChangingRules]: they are being
 * turned on or off, also when they were closed meanwhile.
 */
internal data class PresetsLocalState(
    val notRead: Boolean = false,
    val switchingTo: String? = null,
    val unsaved: UnsavedSheet? = null,
    val renaming: RenameDialog? = null,
    val importing: ImportStep? = null,
    val justAdded: String? = null,
    val savedRules: SavedRulesPage? = null,
    val isChangingRules: Boolean = false
)

/** What preset [preset]'s text rules do: [rules] null while SillyTavern is asked. [changingTo]: the switch is on its way there. */
internal data class SavedRulesPage(val preset: String, val rules: SavedRules? = null, val changingTo: Boolean? = null)

/**
 * Presets: SillyTavern's Chat Completion presets, one tap to use one. The mark is always what SillyTavern
 * reports, never what was tapped.
 */
@HiltViewModel
class PresetsViewModel @Inject constructor(
    private val repository: PresetRepository,
    importRepository: PresetImportRepository,
    isGenerating: IsGeneratingUseCase
) : ViewModel() {

    private val local = MutableStateFlow(PresetsLocalState())

    // A channel: a notice sent while the screen isn't collecting (a rotation) waits for it.
    private val _notices = Channel<PresetsNotice>(Channel.BUFFERED)
    val notices: Flow<PresetsNotice> = _notices.receiveAsFlow()

    val uiState: StateFlow<PresetsUiState> =
        combine(repository.pageState, repository.presets, isGenerating(), local, ::presetsUiState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), PresetsUiState.Loading)

    private val importer = PresetImporter(importRepository, viewModelScope, object : ImportHost {
        override val importStep: ImportStep? get() = local.value.importing
        override fun updateImport(change: (ImportStep?) -> ImportStep?) = local.update { it.copy(importing = change(it.importing)) }
        override suspend fun presetNames(): List<String> = repository.presets.filterNotNull().first().names
        override suspend fun onAdded(name: String, use: Boolean) = afterAdd(name, use)
    })

    init {
        read()
        viewModelScope.launch { closeImportOnReload() }
        viewModelScope.launch {
            combine(repository.pageState, repository.presets, ::Pair).collect { (page, presets) ->
                local.update { it.fitting(page, presets) }
            }
        }
    }

    /** The sheet that asks for a name closes when the page loads again. An add that is on its way finds its own end. */
    private suspend fun closeImportOnReload() {
        var wasReady = false
        repository.pageState.collect { page ->
            if (wasReady && page != PageState.Ready && local.value.importing is ImportStep.Naming) importer.close()
            wasReady = page == PageState.Ready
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
    fun dismissUnsaved() = local.update { it.copy(unsaved = null, justAdded = it.justAdded.takeIf { _ -> it.switchingTo != null }) }

    private fun openSheet(): UnsavedSheet? = content()?.takeIf { it.canChange }?.unsaved

    private fun switchTo(name: String, changes: UnsavedChanges?) {
        if (local.value.switchingTo != null) return
        local.update { it.copy(switchingTo = name) }
        viewModelScope.launch {
            val outcome = repository.use(name, changes)
            val hadSheet = local.value.unsaved != null
            val added = local.value.justAdded == name
            local.update { it.afterSwitch(name, outcome) }
            when (outcome) {
                PresetSwitch.Failed -> _notices.send(if (added) PresetsNotice.AddedNotSwitched(name) else PresetsNotice.SwitchFailed)
                PresetSwitch.CopyFailed -> if (!hadSheet) _notices.send(PresetsNotice.CopyFailed)
                PresetSwitch.Refused -> if (added) _notices.send(PresetsNotice.AddedNotSwitched(name))
                PresetSwitch.Done, PresetSwitch.HasUnsavedChanges -> Unit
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

    /** The user picked the file behind [uri]. [fallbackName]: for a file whose own name can't be used. */
    fun importFile(uri: String, fallbackName: String) = importer.open(uri, fallbackName)

    fun setImportName(name: String) = importer.setName(name)

    fun addImport(use: Boolean) {
        if (content()?.canAdd == true) importer.add(use)
    }

    /** Closes the import's sheet and stops an import that is on its way. */
    fun closeImport() = importer.close()

    private suspend fun afterAdd(name: String, use: Boolean) {
        if (!use) return _notices.send(PresetsNotice.Added(name))
        local.update { it.copy(justAdded = name) }
        switchTo(name, changes = null)
    }

    /** What the rules of the file being imported do. */
    fun showImportRules() = importer.showRules(true)

    /** What saved preset [name]'s rules do. */
    fun openRules(name: String) {
        if (content()?.canChange != true) return
        local.update { it.copy(savedRules = SavedRulesPage(name)) }
        readRules(name)
    }

    fun retryRules() {
        val page = local.value.savedRules?.takeIf { it.rules == SavedRules.Failed } ?: return
        local.update { it.copy(savedRules = page.copy(rules = null)) }
        readRules(page.preset)
    }

    private fun readRules(name: String) {
        viewModelScope.launch {
            val rules = repository.rules(name)
            local.update { it.withRulesPage(name) { page -> page.copy(rules = rules) } }
        }
    }

    /** Back to the list, or to the import's sheet as it was. */
    fun closeRules() {
        importer.showRules(false)
        local.update { it.copy(savedRules = null) }
    }

    /** The switch over the rules: the import's own, or that of a saved preset, which changes right away. */
    fun setRulesOn(on: Boolean) {
        val page = local.value.savedRules ?: return importer.setUseRules(on)
        if (page.changingTo != null || content()?.canChange != true) return
        local.update { it.copy(savedRules = page.copy(changingTo = on), isChangingRules = true) }
        viewModelScope.launch {
            val isChanged = repository.setRules(page.preset, on)
            local.update { it.withRulesPage(page.preset) { open -> open.copy(changingTo = null) }.copy(isChangingRules = false) }
            if (!isChanged) _notices.send(PresetsNotice.RulesNotChanged)
        }
    }

    private fun content(): PresetsUiState.Content? = uiState.value as? PresetsUiState.Content

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}

private fun PresetsLocalState.withRulesPage(preset: String, change: (SavedRulesPage) -> SavedRulesPage) =
    copy(savedRules = savedRules?.let { if (it.preset == preset) change(it) else it })

/** The sheet and the dialog close when what they are about is gone, and the sheet also when the page loads again. */
private fun PresetsLocalState.fitting(page: PageState, presets: Presets?): PresetsLocalState {
    val names = presets?.takeIf { it.isChatCompletion }?.names.orEmpty()
    val fitsSheet = page == PageState.Ready && unsaved?.target in names && unsaved?.target != presets?.selected
    return copy(
        notRead = notRead && presets == null,
        unsaved = unsaved?.takeIf { it.isSavingCopy || fitsSheet },
        // Its own rename takes the old name away before the answer comes.
        renaming = renaming?.takeIf { it.isSaving || it.preset in names },
        savedRules = savedRules?.takeIf { it.preset in names }
    )
}

private fun PresetsLocalState.afterSwitch(name: String, outcome: PresetSwitch) = copy(
    switchingTo = null,
    justAdded = justAdded.takeIf { outcome == PresetSwitch.HasUnsavedChanges || outcome == PresetSwitch.CopyFailed && unsaved != null },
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
    else -> PresetsUiState.Content(
        names = presets.names,
        selected = presets.selected,
        switchingTo = local.switchingTo,
        generating = generating,
        unsaved = local.unsaved,
        renaming = local.renaming,
        rules = presets.rules,
        importing = local.importing,
        rulesPage = local.rulesPage(presets, generating),
        isChangingRules = local.isChangingRules
    )
}

/** The import's rules as they are in its file, or a saved preset's, whose switch shows what SillyTavern reports. */
private fun PresetsLocalState.rulesPage(presets: Presets, generating: Boolean): TextRulesUiState? {
    val naming = (importing as? ImportStep.Naming)?.takeIf { it.showsRules }
    if (naming != null) return TextRulesUiState.Content(naming.file.rules, naming.useRules)
    val page = savedRules ?: return null
    return when (page.rules) {
        null -> TextRulesUiState.Loading
        SavedRules.Failed -> TextRulesUiState.LoadFailed
        is SavedRules.Read -> TextRulesUiState.Content(
            rules = page.rules.rules,
            on = page.changingTo ?: (presets.rules[page.preset]?.on == true),
            generating = generating,
            isChanging = page.changingTo != null
        )
    }
}
