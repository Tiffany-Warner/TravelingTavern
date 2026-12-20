package com.tiffles.travelingtavern.ui.settings.memorybooks.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileConnection

/** A connection's name: Memory Books' provider name, or the app's own for the kinds it names itself. */
@Composable
internal fun connectionName(connection: ProfileConnection): String = when (connection) {
    ProfileConnection.SameAsSillyTavern -> stringResource(R.string.mb_profiles_same_as_sillytavern)
    ProfileConnection.Custom -> stringResource(R.string.mb_profiles_custom)
    ProfileConnection.OwnKey -> stringResource(R.string.mb_profiles_own_key)
    ProfileConnection.Unknown -> stringResource(R.string.mb_profiles_unknown_connection)
    is ProfileConnection.Provider -> connection.name
}

/** "Provider · model", or "Same as SillyTavern" (its model is SillyTavern's). */
@Composable
internal fun connectionLine(profile: MemoryBooksProfile): String {
    val name = connectionName(profile.connection)
    val model = profile.model?.takeIf { it.isNotBlank() && profile.connection != ProfileConnection.SameAsSillyTavern }
    return if (model == null) name else stringResource(R.string.mb_profiles_connection_model, name, model)
}

/**
 * A summary prompt's name: from Memory Books' prompt file, else its key; Memory Books' default when
 * the profile names none; "Custom prompt" when an old custom prompt text wins over it.
 */
@Composable
internal fun promptName(key: String?, names: Map<String, String>, oldCustomPrompt: Boolean = false): String = when {
    oldCustomPrompt -> stringResource(R.string.mb_profiles_prompt_custom)
    key.isNullOrEmpty() -> stringResource(R.string.mb_profiles_prompt_default)
    else -> names[key] ?: key
}
