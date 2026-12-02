package com.tiffles.travelingtavern.ui.apiconnections

import com.tiffles.travelingtavern.domain.model.apiconnections.ConnectionProfile

/** Why a profile name can't be used (New and Rename). */
enum class ProfileNameError {
    Empty,
    Taken,

    /** SillyTavern's name for "no profile" (`<None>`). */
    Reserved
}

/**
 * The New / Rename name dialog. [renamingId] null: a new profile. [name] is the field as typed;
 * [suggested]: still SillyTavern's suggestion, so a late suggestion may replace it.
 */
data class ProfileNameDialog(
    val renamingId: String? = null,
    val name: String = "",
    val suggested: Boolean = false
) {
    val isRename: Boolean get() = renamingId != null
}

/**
 * The name check SillyTavern's own popups make: not empty, not SillyTavern's "no profile" name,
 * not another profile's name (renaming may keep its own).
 */
internal fun profileNameError(
    name: String,
    profiles: List<ConnectionProfile>,
    noneName: String,
    renamingId: String?
): ProfileNameError? = when {
    name.isBlank() -> ProfileNameError.Empty
    noneName.isNotEmpty() && name == noneName -> ProfileNameError.Reserved
    profiles.any { it.name == name && it.id != renamingId } -> ProfileNameError.Taken
    else -> null
}
