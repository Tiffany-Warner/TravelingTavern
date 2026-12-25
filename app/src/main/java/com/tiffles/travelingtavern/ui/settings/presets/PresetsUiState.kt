package com.tiffles.travelingtavern.ui.settings.presets

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.presets.PresetNameError
import com.tiffles.travelingtavern.domain.model.presets.PresetNames

sealed interface PresetsUiState {
    data object Loading : PresetsUiState

    data class Error(val error: PageError) : PresetsUiState

    /** Another API than Chat Completion is on; [apiName] as SillyTavern calls it. */
    data class OtherApi(val apiName: String) : PresetsUiState

    /**
     * [names] in SillyTavern's order. [selected]: the one in use, null when it no longer exists. [switchingTo]: a
     * switch is on its way. [generating]: SillyTavern writes something, so nothing can be changed.
     */
    data class Content(
        val names: List<String>,
        val selected: String?,
        val switchingTo: String? = null,
        val generating: Boolean = false,
        val unsaved: UnsavedSheet? = null,
        val renaming: RenameDialog? = null
    ) : PresetsUiState {
        val canChange: Boolean get() = !generating && switchingTo == null && renaming?.isSaving != true

        val nameError: PresetNameError?
            get() = renaming?.let { it.refusal ?: PresetNames.check(it.name, names, it.preset) }

        val canSaveName: Boolean
            get() = renaming != null && nameError == null && canChange && renaming.name.trim() != renaming.preset
    }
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
enum class PresetsNotice { SwitchFailed, CopyFailed, BothThere, NoAnswer }
