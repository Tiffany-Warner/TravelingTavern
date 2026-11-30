package com.tiffles.travelingtavern.ui.apiconnections

import com.tiffles.travelingtavern.domain.model.ApiChoice
import com.tiffles.travelingtavern.domain.model.ApiConnection
import com.tiffles.travelingtavern.domain.model.ApiForm
import com.tiffles.travelingtavern.domain.model.ApiSetup
import com.tiffles.travelingtavern.domain.model.ApiStatus
import com.tiffles.travelingtavern.domain.model.KeyRule
import com.tiffles.travelingtavern.domain.model.ModelKind
import com.tiffles.travelingtavern.domain.model.PageError

/** The inline banner at the top of API connections (1.11 spec, Errors). */
sealed interface ApiConnectionsError {
    /** "Couldn't connect. Check the key and try again." (setups without an address). */
    data object CheckKey : ApiConnectionsError

    /** "Couldn't reach {address}. Is it running?" */
    data class Unreachable(val address: String) : ApiConnectionsError

    /** "Couldn't save the key." Nothing else changed. */
    data object KeySaveFailed : ApiConnectionsError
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
     * values. [keyTyped]: the key field has text (its value never enters the UI state).
     */
    data class Content(
        val connection: ApiConnection,
        val api: ApiChoice?,
        val setup: ApiSetup?,
        val choices: List<ApiSetup>,
        val address: String,
        val model: String,
        val keyTyped: Boolean = false,
        val connecting: Boolean = false,
        val testing: Boolean = false,
        val generating: Boolean = false,
        val autoConnect: Boolean = connection.autoConnect,
        val error: ApiConnectionsError? = null,
        val showDiscard: Boolean = false,
        val hasChanges: Boolean = false
    ) : ApiConnectionsUiState {

        /** The form's API is Chat Completion (sources) rather than Text Completion (types). */
        val isChat: Boolean get() = api?.form == ApiForm.Chat

        /** The selected source or type has the app's form (else "Set up {name} in Advanced"). */
        val hasForm: Boolean get() = api?.setUp == true && setup?.setUp == true

        val status: ApiStatus get() = connection.status

        /** Connect needs a complete form, no reply generating and no attempt running. */
        val canConnect: Boolean
            get() {
                val current = setup?.takeIf { hasForm } ?: return false
                val keyReady = current.key != KeyRule.Required || keyTyped || current.keySaved
                val addressReady = !current.hasAddress || address.isNotBlank()
                return keyReady && addressReady && !connecting && !testing && !generating
            }

        /** The form's selection is what SillyTavern has selected now (the status line is about it). */
        val isCurrent: Boolean
            get() = api?.id == connection.api && setup?.id == (if (isChat) connection.chatSource else connection.textType)

        /** A list model can be picked once SillyTavern has loaded that list: this setup is the connected one. */
        val canPickModel: Boolean
            get() = setup?.modelKind == ModelKind.List && isCurrent && connection.connected && !generating && !connecting && !testing

        /** Test Message needs a connection (or a skipped check) and nothing else running. */
        val canTestMessage: Boolean
            get() = connection.connected && !generating && !connecting && !testing

        /** Back asks first: a typed key or a changed API, source, type or address would be lost. */
        val asksBeforeLeaving: Boolean get() = keyTyped || hasChanges
    }
}
