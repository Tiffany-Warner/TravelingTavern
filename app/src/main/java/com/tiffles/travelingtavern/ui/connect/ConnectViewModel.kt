package com.tiffles.travelingtavern.ui.connect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import com.tiffles.travelingtavern.domain.model.connection.PasswordUpdate
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.model.connection.normalizeServerUrl
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import com.tiffles.travelingtavern.domain.usecase.connection.TestConnectionUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * [savedPasswordServer] and [savedPasswordUsername]: Change server (1.8) — the saved server's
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
     * saved password is kept (decisions 3 and 9).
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
}

@HiltViewModel
class ConnectViewModel @Inject constructor(
    private val testConnection: TestConnectionUseCase,
    private val repository: ServerConfigRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConnectUiState())
    val uiState: StateFlow<ConnectUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ConnectEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<ConnectEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch { repository.observe().first()?.let(::showSaved) }
    }

    fun onUrlChange(url: String) = edit { copy(url = url) }

    fun onLoginEnabledChange(enabled: Boolean) = edit { copy(loginEnabled = enabled) }

    fun onUsernameChange(username: String) = edit { copy(username = username) }

    fun onPasswordChange(password: String) = edit { copy(password = password) }

    /**
     * Tests the entered server and, if it is SillyTavern and the login works, saves it and
     * emits [ConnectEvent.Saved]. On failure the inputs stay as they are.
     */
    fun connect() {
        val state = _uiState.value
        if (!state.canConnect) return
        _uiState.update { it.copy(status = ConnectStatus.Connecting) }
        viewModelScope.launch {
            val username = state.username.takeIf { state.loginEnabled }
            val password = state.password.takeIf { state.loginEnabled }
            val result = testConnection(
                rawUrl = state.url,
                username = username,
                password = password,
                useSavedPassword = state.keepsSavedPassword
            )
            val baseUrl = normalizeServerUrl(state.url)
            if (result is ConnectionResult.Success && baseUrl != null) {
                save(state, baseUrl)
            } else {
                onFailed(if (baseUrl == null) ConnectionResult.InvalidUrl else result)
            }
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
        _events.emit(ConnectEvent.Saved)
    }

    /**
     * Change server (1.8): the saved address and username, the login switch on when a login is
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
