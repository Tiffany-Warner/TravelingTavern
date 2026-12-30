package com.tiffles.travelingtavern.ui.apiconnections

import com.tiffles.travelingtavern.domain.model.apiconnections.ApiChoice
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiForm
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiSetup
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiStatus
import com.tiffles.travelingtavern.domain.model.apiconnections.KeyRule
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelKind
import com.tiffles.travelingtavern.domain.model.PageError

/** The inline banner at the top of API connections. */
sealed interface ApiConnectionsError {
    /** "Couldn't connect. Check the key and try again." (setups without an address). */
    data object CheckKey : ApiConnectionsError

    /** "Couldn't reach {address}. Is it running?" */
    data class Unreachable(val address: String) : ApiConnectionsError

    /** "Couldn't save the key." Nothing else changed. */
    data object KeySaveFailed : ApiConnectionsError

    /** "Couldn't update the profile." A profile command failed or didn't answer in time. */
    data object ProfileFailed : ApiConnectionsError
}

/**
 * What the user changed on the form; null fields follow SillyTavern. Changing the API, source or
 * type drops [address] and [model], which belong to the old one.
 */
data class ApiEdits(
    val api: String? = null,
    val source: String? = null,
    val type: String? = null,
    val address: String? = null,
    val model: String? = null
)

sealed interface ApiConnectionsUiState {
    data object Loading : ApiConnectionsUiState

    data class Error(val error: PageError) : ApiConnectionsUiState

    /**
     * The form over SillyTavern's [connection]. [api] and [setup] are what the form has selected
     * ([setup] null when the API isn't one the app sets up); [address] and [model] the form's
     * values. [keyTyped]: the key field has text (its value never enters the UI state);
     * [keyVisible]: that text is shown rather than masked.
     */
    data class Content(
        val connection: ApiConnection,
        val api: ApiChoice?,
        val setup: ApiSetup?,
        val choices: List<ApiSetup>,
        val address: String,
        val model: String,
        val keyTyped: Boolean = false,
        val keyVisible: Boolean = false,
        val connecting: Boolean = false,
        val testing: Boolean = false,
        val generating: Boolean = false,
        val autoConnect: Boolean = connection.autoConnect,
        val error: ApiConnectionsError? = null,
        val showDiscard: Boolean = false,
        val hasChanges: Boolean = false,
        /** A typed model differs from SillyTavern's (not asked about on Back, but not saved either). */
        val modelChanged: Boolean = false,
        val profileSheet: Boolean = false,
        val nameDialog: ProfileNameDialog? = null,
        val confirmDeleteProfile: Boolean = false,
        /** Connect waits for the user's yes to a key that goes to an http:// address. */
        val confirmUnencrypted: Boolean = false,
        val profileBusy: Boolean = false
    ) : ApiConnectionsUiState {

        /** The form's API is Chat Completion (sources) rather than Text Completion (types). */
        val isChat: Boolean get() = api?.form == ApiForm.Chat

        /** The selected source or type has the app's form (else "Set up {name} in full SillyTavern"). */
        val hasForm: Boolean get() = api?.setUp == true && setup?.setUp == true

        val status: ApiStatus get() = connection.status

        /** Connect needs a complete form, no reply generating and no attempt running. */
        val canConnect: Boolean
            get() {
                val current = setup?.takeIf { hasForm } ?: return false
                val keyReady = current.key != KeyRule.Required || keyTyped || current.keySaved
                val addressReady = !current.hasAddress || address.isNotBlank()
                return keyReady && addressReady && !connecting && !testing && !generating && !profileBusy
            }

        /** The form's selection is what SillyTavern has selected now (the status line is about it). */
        val isCurrent: Boolean
            get() = api?.id == connection.api && setup?.id == (if (isChat) connection.chatSource else connection.textType)

        /** A list model can be picked once SillyTavern has loaded that list: this setup is the connected one. */
        val canPickModel: Boolean
            get() = setup?.modelKind == ModelKind.List && isCurrent && connection.connected && !generating && !connecting &&
                !testing && !profileBusy

        /** Anything on the form SillyTavern doesn't have yet: Test Message would test the old settings. */
        val hasUnsavedChanges: Boolean get() = keyTyped || hasChanges || modelChanged

        /**
         * Test Message needs a connection (or a skipped check), nothing else running and no unsaved
         * change, so it never tests settings SillyTavern doesn't have yet.
         */
        val canTestMessage: Boolean
            get() = connection.connected && !hasUnsavedChanges && !generating && !connecting && !testing && !profileBusy

        /** The profile row, its sheet and its menu: not while anything else runs, a reply included. */
        val canUseProfiles: Boolean get() = !generating && !connecting && !testing && !profileBusy

        /**
         * New profile and Save current settings save SillyTavern's current connection, so they wait
         * for unsaved changes to be connected.
         */
        val canSaveToProfile: Boolean get() = canUseProfiles && !hasUnsavedChanges

        /** The name dialog's current problem, if any. */
        val nameError: ProfileNameError?
            get() = nameDialog?.let { profileNameError(it.name, connection.profiles, connection.noneProfileName, it.renamingId) }

        /** Back asks first: a typed key or a changed API, source, type or address would be lost. */
        val asksBeforeLeaving: Boolean get() = keyTyped || hasChanges
    }
}
