package com.tiffles.travelingtavern.ui.apiconnections

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiActionOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnectOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnectRequest
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiForm
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiSetup
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelKind
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.apiconnections.TestMessageOutcome
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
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
    /** The typed key is shown instead of masked (the eye); only while something is typed. */
    val keyVisible: Boolean = false,
    val connecting: Boolean = false,
    /** Test Message is waiting for the model's answer. */
    val testing: Boolean = false,
    /** The Auto-connect switch while its save is on the way; null otherwise. */
    val autoConnectPending: Boolean? = null,
    val error: ApiConnectionsError? = null,
    val showDiscard: Boolean = false,
    val profileSheet: Boolean = false,
    val nameDialog: ProfileNameDialog? = null,
    val confirmDeleteProfile: Boolean = false,
    val confirmUnencrypted: Boolean = false,
    val profileBusy: Boolean = false
)

sealed interface ApiConnectionsEvent {
    data object Close : ApiConnectionsEvent

    /** Open the model list for SillyTavern's selected setup. */
    data object OpenModels : ApiConnectionsEvent

    /** Test Message's result for the snackbar: [answered] or not. */
    data class TestResult(val answered: Boolean) : ApiConnectionsEvent

    /** "Saved to {name}" after Save current settings. */
    data class ProfileSaved(val name: String) : ApiConnectionsEvent
}

/**
 * API connections: SillyTavern's connection, set up through its own code. The typed key
 * lives only in [keyField] (not in the UI state, not saved anywhere) and is cleared after every
 * Connect, whatever the outcome, unless Connect asked something first and sent nothing.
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
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), ApiConnectionsUiState.Loading)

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

    /**
     * The key field changed: only whether it has text reaches the state. An empty field masks again, and keeps
     * the error: Connect empties the field itself.
     */
    fun onKeyChanged(typed: Boolean) =
        local.update { it.copy(keyTyped = typed, keyVisible = it.keyVisible && typed, error = if (typed) null else it.error) }

    /** The eye: shows or masks what's typed. Nothing to show without a typed key (a saved key never is). */
    fun toggleKeyVisible() = local.update { if (it.keyTyped) it.copy(keyVisible = !it.keyVisible) else it }

    /** Masks the key again: the screen left view (another screen, the app in the background). */
    fun hideKey() = local.update { it.copy(keyVisible = false) }

    fun connect() = connect(unencrypted = false)

    /** The user said yes: the key may go to an http:// address. */
    fun connectUnencrypted() {
        if (content()?.confirmUnencrypted != true) return
        dismissUnencrypted()
        connect(unencrypted = true)
    }

    fun dismissUnencrypted() = local.update { it.copy(confirmUnencrypted = false) }

    private fun connect(unencrypted: Boolean) {
        val content = content()?.takeIf { it.canConnect } ?: return
        val setup = content.setup ?: return
        val request = connectRequest(content, setup, keyField.text.toString(), unencrypted)
        local.update { it.copy(connecting = true, error = null) }
        viewModelScope.launch {
            var outcome: ApiConnectOutcome? = null
            try {
                outcome = repository.connect(request)
            } finally {
                if (outcome != ApiConnectOutcome.AsksUnencrypted) clearKey()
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

    // ---- Connection profiles: each goes through SillyTavern; delete always asks first.

    fun openProfiles() {
        if (content()?.canUseProfiles == true) local.update { it.copy(profileSheet = true) }
    }

    fun dismissProfiles() = local.update { it.copy(profileSheet = false) }

    /** Picks profile [id] (null: none): SillyTavern applies it, and the form follows. */
    fun pickProfile(id: String?) {
        local.update { it.copy(profileSheet = false) }
        if (content()?.canUseProfiles != true) return
        // A typed key belongs to the old selection: never carried into the applied profile's source.
        clearKey()
        runProfileAction(onDone = { it.copy(edits = ApiEdits()) }) { repository.selectProfile(id) }
    }

    fun newProfile() {
        if (content()?.canSaveToProfile != true) return
        local.update { it.copy(nameDialog = ProfileNameDialog(suggested = true)) }
        viewModelScope.launch {
            val suggestion = repository.suggestProfileName() ?: return@launch
            // Only while the field still holds the (empty) suggestion: never over what was typed.
            local.update { state ->
                val dialog = state.nameDialog?.takeIf { !it.isRename && it.suggested } ?: return@update state
                state.copy(nameDialog = dialog.copy(name = suggestion))
            }
        }
    }

    fun renameProfile() {
        val content = content()?.takeIf { it.canUseProfiles } ?: return
        val profile = content.connection.selectedProfile ?: return
        local.update { it.copy(nameDialog = ProfileNameDialog(renamingId = profile.id, name = profile.name)) }
    }

    fun setProfileName(name: String) = local.update { state ->
        state.copy(nameDialog = state.nameDialog?.copy(name = name, suggested = false))
    }

    fun dismissNameDialog() = local.update { if (it.profileBusy) it else it.copy(nameDialog = null) }

    /** Create or Rename from the dialog, once the name passes SillyTavern's checks. */
    fun confirmProfileName() {
        val content = content() ?: return
        val dialog = content.nameDialog ?: return
        if (content.nameError != null || !content.canUseProfiles) return
        if (!dialog.isRename && !content.canSaveToProfile) return
        val renamingId = dialog.renamingId
        runProfileAction(onDone = { it.copy(nameDialog = null) }) {
            if (renamingId == null) repository.createProfile(dialog.name) else repository.renameProfile(renamingId, dialog.name)
        }
    }

    /** Save current settings: overwrites the selected profile, as SillyTavern's save button does. */
    fun saveProfile() {
        val content = content()?.takeIf { it.canSaveToProfile } ?: return
        val profile = content.connection.selectedProfile ?: return
        runProfileAction(onSaved = { _events.send(ApiConnectionsEvent.ProfileSaved(profile.name)) }) { repository.updateProfile() }
    }

    fun askDeleteProfile() {
        if (content()?.let { it.canUseProfiles && it.connection.selectedProfile != null } == true) {
            local.update { it.copy(confirmDeleteProfile = true) }
        }
    }

    fun dismissDeleteProfile() = local.update { if (it.profileBusy) it else it.copy(confirmDeleteProfile = false) }

    /** Only from the confirm dialog: deletes the selected profile in SillyTavern. */
    fun confirmDeleteProfile() {
        val content = content() ?: return
        val profile = content.connection.selectedProfile ?: return
        if (!content.confirmDeleteProfile || !content.canUseProfiles) return
        runProfileAction(onDone = { it.copy(confirmDeleteProfile = false) }) { repository.deleteProfile(profile.id) }
    }

    /**
     * One profile action at a time. Done applies [onDone] and runs [onSaved]; Failed shows "Couldn't
     * update the profile." and closes the dialogs; Refused only closes them (the scrim explains).
     */
    private fun runProfileAction(
        onDone: (ApiLocalState) -> ApiLocalState = { it },
        onSaved: suspend () -> Unit = {},
        action: suspend () -> ApiActionOutcome
    ) {
        if (local.value.profileBusy) return
        local.update { it.copy(profileBusy = true, error = null) }
        viewModelScope.launch {
            val outcome = action()
            local.update { state ->
                val idle = state.copy(profileBusy = false)
                when (outcome) {
                    ApiActionOutcome.Done -> onDone(idle)
                    ApiActionOutcome.Failed ->
                        idle.copy(error = ApiConnectionsError.ProfileFailed, nameDialog = null, confirmDeleteProfile = false)
                    ApiActionOutcome.Refused -> idle.copy(nameDialog = null, confirmDeleteProfile = false)
                }
            }
            if (outcome == ApiActionOutcome.Done) onSaved()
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
        local.update { it.copy(keyTyped = false, keyVisible = false) }
    }

    private fun content(): ApiConnectionsUiState.Content? = uiState.value as? ApiConnectionsUiState.Content

    /** Form edits are ignored while Connect runs: the fields are read-only then. */
    private inline fun edit(crossinline change: (ApiEdits) -> ApiEdits) =
        local.update { if (it.connecting || it.profileBusy) it else it.copy(edits = change(it.edits), error = null) }

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}

/** What Connect sends: the key only when typed, the address and a typed model only when they changed. */
internal fun connectRequest(content: ApiConnectionsUiState.Content, setup: ApiSetup, key: String, unencrypted: Boolean) = ApiConnectRequest(
    api = content.api?.id.orEmpty(),
    source = setup.id.takeIf { content.isChat },
    type = setup.id.takeIf { !content.isChat },
    key = key.takeIf { it.isNotBlank() },
    url = content.address.takeIf { setup.hasAddress && it.isNotBlank() && it != setup.address },
    model = content.model.takeIf { setup.modelKind == ModelKind.Text && it.isNotBlank() && it != setup.model.orEmpty() },
    unencrypted = unencrypted
)

/** After Connect: success drops the edits (SillyTavern has them now); a failure keeps them and shows why. */
internal fun ApiLocalState.afterConnect(
    outcome: ApiConnectOutcome,
    content: ApiConnectionsUiState.Content,
    setup: ApiSetup
): ApiLocalState = when (outcome) {
    ApiConnectOutcome.Connected -> copy(connecting = false, edits = ApiEdits(), error = null)
    ApiConnectOutcome.Refused -> copy(connecting = false)
    ApiConnectOutcome.AsksUnencrypted -> copy(connecting = false, confirmUnencrypted = true)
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
    val modelChanged = edits.model != null && edits.model != setup?.model.orEmpty()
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
        keyVisible = local.keyVisible,
        connecting = local.connecting,
        testing = local.testing,
        generating = generating,
        autoConnect = local.autoConnectPending ?: connection.autoConnect,
        error = local.error,
        showDiscard = local.showDiscard,
        hasChanges = changed,
        modelChanged = modelChanged,
        profileSheet = local.profileSheet,
        nameDialog = local.nameDialog,
        confirmDeleteProfile = local.confirmDeleteProfile,
        confirmUnencrypted = local.confirmUnencrypted,
        profileBusy = local.profileBusy
    )
}
