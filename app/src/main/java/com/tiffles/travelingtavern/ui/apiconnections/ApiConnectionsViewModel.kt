package com.tiffles.travelingtavern.ui.apiconnections

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.ApiConnectOutcome
import com.tiffles.travelingtavern.domain.model.ApiConnectRequest
import com.tiffles.travelingtavern.domain.model.ApiConnection
import com.tiffles.travelingtavern.domain.model.ApiForm
import com.tiffles.travelingtavern.domain.model.ApiSetup
import com.tiffles.travelingtavern.domain.model.ModelKind
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.TestMessageOutcome
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Screen-only state: what isn't SillyTavern's. Never holds the key. */
internal data class ApiLocalState(
    val edits: ApiEdits = ApiEdits(),
    val keyTyped: Boolean = false,
    val connecting: Boolean = false,
    /** Test Message is waiting for the model's answer. */
    val testing: Boolean = false,
    /** The Auto-connect switch while its save is on the way; null otherwise. */
    val autoConnectPending: Boolean? = null,
    val error: ApiConnectionsError? = null,
    val showDiscard: Boolean = false
)

sealed interface ApiConnectionsEvent {
    data object Close : ApiConnectionsEvent

    /** Open the model list for SillyTavern's selected setup. */
    data object OpenModels : ApiConnectionsEvent

    /** Test Message's result for the snackbar: [answered] or not. */
    data class TestResult(val answered: Boolean) : ApiConnectionsEvent
}

/**
 * API connections (1.11): SillyTavern's connection, set up through its own code. The typed key
 * lives only in [keyField] (not in the UI state, not saved anywhere) and is cleared after every
 * Connect, whatever the outcome.
 */
@HiltViewModel
class ApiConnectionsViewModel @Inject constructor(
    private val repository: ApiConnectionRepository
) : ViewModel() {

    /** The API key field. Not saveable on purpose: a key never outlives the screen. */
    val keyField = TextFieldState()

    private val local = MutableStateFlow(ApiLocalState())

    // A channel: an event sent while the screen isn't collecting (a rotation) waits for it.
    private val _events = Channel<ApiConnectionsEvent>(Channel.BUFFERED)
    val events: Flow<ApiConnectionsEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<ApiConnectionsUiState> =
        combine(repository.pageState, repository.connection, repository.generating, local) { page, connection, generating, state ->
            apiConnectionsUiState(page, connection, generating, state)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ApiConnectionsUiState.Loading)

    init {
        // The desktop may have changed the connection since the last report.
        viewModelScope.launch { repository.refresh() }
    }

    fun retry() = repository.retry()

    fun selectApi(id: String) = edit { it.copy(api = id, address = null, model = null) }

    /** A Chat Completion source or Text Completion type, depending on the form's API. */
    fun selectChoice(id: String) {
        val content = content() ?: return
        edit { if (content.isChat) it.copy(source = id, address = null, model = null) else it.copy(type = id, address = null, model = null) }
    }

    fun setAddress(value: String) = edit { it.copy(address = value) }

    fun setModel(value: String) = edit { it.copy(model = value) }

    /** The key field changed: only whether it has text reaches the state. */
    fun onKeyChanged(typed: Boolean) = local.update { it.copy(keyTyped = typed, error = null) }

    fun connect() {
        val content = content()?.takeIf { it.canConnect } ?: return
        val setup = content.setup ?: return
        val request = connectRequest(content, setup, keyField.text.toString())
        local.update { it.copy(connecting = true, error = null) }
        viewModelScope.launch {
            val outcome = try {
                repository.connect(request)
            } finally {
                clearKey()
            }
            local.update { it.afterConnect(outcome, content, setup) }
        }
    }

    /** The model row: opens SillyTavern's list once this setup is connected. */
    fun openModels() {
        if (content()?.canPickModel == true) _events.trySend(ApiConnectionsEvent.OpenModels)
    }

    /** Test Message: one short generation, only from this tap (never retried or sent on its own). */
    fun testMessage() {
        if (content()?.canTestMessage != true) return
        local.update { it.copy(testing = true) }
        viewModelScope.launch {
            val outcome = repository.testMessage()
            local.update { it.copy(testing = false) }
            if (outcome != TestMessageOutcome.Refused) {
                _events.send(ApiConnectionsEvent.TestResult(answered = outcome == TestMessageOutcome.Answered))
            }
        }
    }

    fun setAutoConnect(enabled: Boolean) {
        val content = content() ?: return
        if (content.generating || local.value.autoConnectPending != null) return
        local.update { it.copy(autoConnectPending = enabled) }
        viewModelScope.launch {
            repository.setAutoConnect(enabled)
            // On success SillyTavern reports the new value; on failure its old one stays.
            local.update { it.copy(autoConnectPending = null) }
        }
    }

    /** Back: asks first when a typed key or a change would be lost. While connecting it just leaves. */
    fun back() {
        val content = content()
        if (content != null && content.asksBeforeLeaving && !content.connecting) {
            local.update { it.copy(showDiscard = true) }
        } else {
            leave()
        }
    }

    fun keepEditing() = local.update { it.copy(showDiscard = false) }

    fun discard() {
        local.update { it.copy(showDiscard = false) }
        leave()
    }

    private fun leave() {
        clearKey()
        _events.trySend(ApiConnectionsEvent.Close)
    }

    private fun clearKey() {
        keyField.clearText()
        local.update { it.copy(keyTyped = false) }
    }

    private fun content(): ApiConnectionsUiState.Content? = uiState.value as? ApiConnectionsUiState.Content

    /** Form edits are ignored while Connect runs: the fields are read-only then. */
    private inline fun edit(crossinline change: (ApiEdits) -> ApiEdits) =
        local.update { if (it.connecting) it else it.copy(edits = change(it.edits), error = null) }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** What Connect sends: the key only when typed, the address and a typed model only when they changed. */
internal fun connectRequest(content: ApiConnectionsUiState.Content, setup: ApiSetup, key: String) = ApiConnectRequest(
    api = content.api?.id.orEmpty(),
    source = setup.id.takeIf { content.isChat },
    type = setup.id.takeIf { !content.isChat },
    key = key.takeIf { it.isNotBlank() },
    url = content.address.takeIf { setup.hasAddress && it.isNotBlank() && it != setup.address },
    model = content.model.takeIf { setup.modelKind == ModelKind.Text && it.isNotBlank() && it != setup.model.orEmpty() }
)

/** After Connect: success drops the edits (SillyTavern has them now); a failure keeps them and shows why. */
internal fun ApiLocalState.afterConnect(
    outcome: ApiConnectOutcome,
    content: ApiConnectionsUiState.Content,
    setup: ApiSetup
): ApiLocalState = when (outcome) {
    ApiConnectOutcome.Connected -> copy(connecting = false, edits = ApiEdits(), error = null)
    ApiConnectOutcome.Refused -> copy(connecting = false)
    ApiConnectOutcome.KeyFailed -> copy(connecting = false, error = ApiConnectionsError.KeySaveFailed)
    ApiConnectOutcome.NotConnected, ApiConnectOutcome.Failed -> copy(
        connecting = false,
        error = if (setup.hasAddress) ApiConnectionsError.Unreachable(content.address) else ApiConnectionsError.CheckKey
    )
}

internal fun apiConnectionsUiState(
    page: PageState,
    connection: ApiConnection?,
    generating: Boolean,
    local: ApiLocalState
): ApiConnectionsUiState = when {
    page is PageState.Error -> ApiConnectionsUiState.Error(page.error)
    connection == null -> ApiConnectionsUiState.Loading
    else -> content(connection, generating, local)
}

private fun content(connection: ApiConnection, generating: Boolean, local: ApiLocalState): ApiConnectionsUiState.Content {
    val edits = local.edits
    val api = connection.apis.firstOrNull { it.id == (edits.api ?: connection.api) }
    val isChat = api?.form == ApiForm.Chat
    val choices = if (isChat) connection.chatSources else connection.textTypes
    val choiceId = if (isChat) edits.source ?: connection.chatSource else edits.type ?: connection.textType
    val setup = choices.firstOrNull { it.id == choiceId }
    val address = edits.address ?: setup?.address.orEmpty()
    val model = edits.model ?: setup?.model.orEmpty()
    val changed = (edits.api != null && edits.api != connection.api) ||
        (edits.source != null && edits.source != connection.chatSource) ||
        (edits.type != null && edits.type != connection.textType) ||
        (edits.address != null && edits.address != setup?.address)
    return ApiConnectionsUiState.Content(
        connection = connection,
        api = api,
        setup = setup,
        choices = choices,
        address = address,
        model = model,
        keyTyped = local.keyTyped,
        connecting = local.connecting,
        testing = local.testing,
        generating = generating,
        autoConnect = local.autoConnectPending ?: connection.autoConnect,
        error = local.error,
        showDiscard = local.showDiscard,
        hasChanges = changed
    )
}
