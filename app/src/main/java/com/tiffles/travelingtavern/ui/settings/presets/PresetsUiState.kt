package com.tiffles.travelingtavern.ui.settings.presets

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.presets.PresetNameError
import com.tiffles.travelingtavern.domain.model.presets.PresetNames
import com.tiffles.travelingtavern.domain.model.presets.PresetRules
import com.tiffles.travelingtavern.domain.model.presets.RulesState

sealed interface PresetsUiState {
    data object Loading : PresetsUiState

    data class Error(val error: PageError) : PresetsUiState

    /** Another API than Chat Completion is on; [apiName] as SillyTavern calls it. */
    data class OtherApi(val apiName: String) : PresetsUiState

    /**
     * [names] in SillyTavern's order. [selected]: the one in use, null when it no longer exists. [switchingTo]: a
     * switch is on its way. [generating]: SillyTavern writes something, so nothing can be changed. [rules]: by name,
     * the presets with text rules. [rulesPage]: what a preset's rules do, in place of the list. [isChangingRules]: also
     * after that was closed.
     */
    data class Content(
        val names: List<String>,
        val selected: String?,
        val switchingTo: String? = null,
        val generating: Boolean = false,
        val unsaved: UnsavedSheet? = null,
        val renaming: RenameDialog? = null,
        val rules: Map<String, RulesState> = emptyMap(),
        val importing: ImportStep? = null,
        val rulesPage: TextRulesUiState? = null,
        val isChangingRules: Boolean = false
    ) : PresetsUiState {
        val canChange: Boolean
            get() = !generating && !isChangingRules && switchingTo == null && renaming?.isSaving != true &&
                importing != ImportStep.Opening && importing != ImportStep.Adding

        val nameError: PresetNameError?
            get() = renaming?.let { it.refusal ?: PresetNames.check(it.name, names, it.preset) }

        val canSaveName: Boolean
            get() = renaming != null && nameError == null && canChange && renaming.name.trim() != renaming.preset

        val importNameError: PresetNameError?
            get() = (importing as? ImportStep.Naming)?.let { PresetNames.check(it.name, names) }

        val canAdd: Boolean get() = importing is ImportStep.Naming && importNameError == null && canChange
    }
}

/** What a preset's text rules do, and their switch. */
sealed interface TextRulesUiState {
    data object Loading : TextRulesUiState
    data object LoadFailed : TextRulesUiState

    /** [generating]: they can't be switched, because something is being written. [isChanging]: SillyTavern is still at the last tap. */
    data class Content(
        val rules: PresetRules,
        val on: Boolean,
        val generating: Boolean = false,
        val isChanging: Boolean = false
    ) : TextRulesUiState
}

/** The sheet that asks what to do with unsaved settings before a switch to [target]. */
data class UnsavedSheet(val target: String, val isSavingCopy: Boolean = false, val copyFailed: Boolean = false)

/** The Rename dialog of [preset]. [refusal]: what SillyTavern said about [name], until it is edited. */
data class RenameDialog(
    val preset: String,
    val name: String = preset,
    val isSaving: Boolean = false,
    val refusal: PresetNameError? = null,
    val failed: Boolean = false
)

/** What a snackbar says. */
sealed interface PresetsNotice {
    data object SwitchFailed : PresetsNotice
    data object CopyFailed : PresetsNotice
    data object BothThere : PresetsNotice
    data object NoAnswer : PresetsNotice
    data object RulesNotChanged : PresetsNotice
    data class Added(val name: String) : PresetsNotice
    data class AddedNotSwitched(val name: String) : PresetsNotice
}
