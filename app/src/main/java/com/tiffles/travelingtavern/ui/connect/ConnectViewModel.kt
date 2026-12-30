package com.tiffles.travelingtavern.ui.connect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import com.tiffles.travelingtavern.domain.model.connection.PasswordUpdate
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.model.connection.isSameHost
import com.tiffles.travelingtavern.domain.model.connection.normalizeServerUrl
import com.tiffles.travelingtavern.domain.repository.LocalNetworkAccess
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import com.tiffles.travelingtavern.domain.usecase.connection.TestConnectionUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * [savedPasswordServer] and [savedPasswordUsername]: for changing the server, the saved server's
 * address and username while a login with a password is saved, null otherwise. The password
 * itself never reaches this state.
 */
data class ConnectUiState(
    val url: String = "",
    val loginEnabled: Boolean = false,
    val username: String = "",
    val password: String = "",
    val status: ConnectStatus = ConnectStatus.Idle,
    val savedPasswordServer: String? = null,
    val savedPasswordUsername: String? = null
) {
    val isConnecting: Boolean
        get() = status is ConnectStatus.Connecting

    val canConnect: Boolean
        get() = url.isNotBlank() && !isConnecting

    private val passwordLeftEmpty: Boolean
        get() = loginEnabled && password.isEmpty() && savedPasswordServer != null

    /**
     * The password field is empty and the address and username are still the saved ones: the
     * saved password is kept.
     */
    val keepsSavedPassword: Boolean
        get() = passwordLeftEmpty &&
            normalizeServerUrl(url) == savedPasswordServer &&
            username == savedPasswordUsername

    /** The password field is empty but the address or username changed: the saved password won't go to it. */
    val savedPasswordNeedsRetyping: Boolean
        get() = passwordLeftEmpty && !keepsSavedPassword
}

sealed class ConnectStatus {
    data object Idle : ConnectStatus()
    data object Connecting : ConnectStatus()

    /** The last attempt failed with [result] (never [ConnectionResult.Success]). */
    data class Failed(val result: ConnectionResult) : ConnectStatus()
}

sealed class ConnectEvent {
    data object Saved : ConnectEvent()

    /** Show Android's question for the local network; the answer goes to [ConnectViewModel.onLocalNetworkAnswered]. */
    data object AskForLocalNetwork : ConnectEvent()
}

@HiltViewModel
class ConnectViewModel @Inject constructor(
    private val testConnection: TestConnectionUseCase,
    private val repository: ServerConfigRepository,
    private val localNetwork: LocalNetworkAccess
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConnectUiState())
    val uiState: StateFlow<ConnectUiState> = _uiState.asStateFlow()

    private val _events = Channel<ConnectEvent>(Channel.BUFFERED)
    val events: Flow<ConnectEvent> = _events.receiveAsFlow()

    init {
        viewModelScope.launch { repository.observe().first()?.let(::showSaved) }
    }

    fun onUrlChange(url: String) = edit { copy(url = url) }

    fun onLoginEnabledChange(enabled: Boolean) = edit { copy(loginEnabled = enabled) }

    fun onUsernameChange(username: String) = edit { copy(username = username) }

    fun onPasswordChange(password: String) = edit { copy(password = password) }

    /**
     * Connects to the entered server. When it is on the phone's own network and Android's permission for that is
     * missing, asks for it first.
     */
    fun connect() {
        val state = _uiState.value
        if (!state.canConnect) return
        _uiState.update { it.copy(status = ConnectStatus.Connecting) }
        viewModelScope.launch {
            if (isLocalNetworkMissing(state.url)) _events.send(ConnectEvent.AskForLocalNetwork) else tryServer(state)
        }
    }

    /**
     * The question was answered. Refused, the server is tried all the same: a VPN can lead to a home address too.
     */
    fun onLocalNetworkAnswered() {
        val state = _uiState.value
        if (state.isConnecting) viewModelScope.launch { tryServer(state) }
    }

    private suspend fun isLocalNetworkMissing(url: String): Boolean =
        normalizeServerUrl(url)?.let { localNetwork.isMissingFor(it) } == true

    /**
     * Tests the entered server and, if it is SillyTavern and the login works, saves it and
     * emits [ConnectEvent.Saved]. On failure the inputs stay as they are. When the address only leads to
     * another scheme or port of the same host (http to https), that address goes in the field and is
     * tested and saved in its place, once ([mayMove]): the app shows pages of the saved address only.
     */
    private suspend fun tryServer(state: ConnectUiState, mayMove: Boolean = true) {
        val username = state.username.takeIf { state.loginEnabled }
        val password = state.password.takeIf { state.loginEnabled }
        val result = testConnection(
            rawUrl = state.url,
            username = username,
            password = password,
            useSavedPassword = state.keepsSavedPassword
        )
        val baseUrl = normalizeServerUrl(state.url)
        when {
            baseUrl == null -> onFailed(ConnectionResult.InvalidUrl)
            result is ConnectionResult.Success -> save(state, baseUrl)
            result is ConnectionResult.Moved && mayMove && isSameHost(baseUrl, movedTo = result.baseUrl) -> {
                _uiState.update { it.copy(url = result.baseUrl) }
                tryServer(state.copy(url = result.baseUrl), mayMove = false)
            }
            result is ConnectionResult.Unreachable && isLocalNetworkMissing(state.url) -> onFailed(ConnectionResult.LocalNetworkBlocked)
            else -> onFailed(result)
        }
    }

    private suspend fun save(state: ConnectUiState, baseUrl: String) {
        val username = state.username.takeIf { state.loginEnabled && it.isNotBlank() }
        val password = when {
            state.loginEnabled && state.password.isNotEmpty() -> PasswordUpdate.Replace(state.password)
            state.keepsSavedPassword -> PasswordUpdate.Keep
            else -> PasswordUpdate.Clear
        }
        repository.save(baseUrl = baseUrl, username = username, password = password)
        _events.send(ConnectEvent.Saved)
    }

    /**
     * For changing the server: the saved address and username, the login switch on when a login is
     * saved. The password field stays empty. Skipped if the user already started typing.
     */
    private fun showSaved(config: ServerConfig) = _uiState.update {
        val hasSavedPassword = config.hasPassword && config.username != null
        val saved = it.copy(
            savedPasswordServer = config.baseUrl.takeIf { hasSavedPassword },
            savedPasswordUsername = config.username.takeIf { hasSavedPassword }
        )
        if (it.url.isNotEmpty() || it.loginEnabled || it.username.isNotEmpty()) {
            saved
        } else {
            saved.copy(
                url = config.baseUrl,
                loginEnabled = config.username != null,
                username = config.username.orEmpty()
            )
        }
    }

    private fun onFailed(result: ConnectionResult) {
        _uiState.update {
            it.copy(
                status = ConnectStatus.Failed(result),
                // The server asked for a login the user hadn't turned on: reveal the fields.
                loginEnabled = it.loginEnabled || result is ConnectionResult.AuthRequired
            )
        }
    }

    /** Any input change clears the last error. Ignored while connecting (the fields are disabled). */
    private fun edit(transform: ConnectUiState.() -> ConnectUiState) {
        _uiState.update { if (it.isConnecting) it else it.transform().copy(status = ConnectStatus.Idle) }
    }
}
