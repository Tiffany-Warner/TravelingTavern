package com.tiffles.travelingtavern.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.BuildConfig
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import com.tiffles.travelingtavern.domain.repository.LeaseRepository
import com.tiffles.travelingtavern.domain.repository.PersonaRepository
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The Personas row's status line (1.8b S1). */
sealed interface DefaultPersona {
    /** SillyTavern hasn't reported the persona list yet (decision 6). */
    data object Checking : DefaultPersona

    data object None : DefaultPersona

    data class Named(val name: String) : DefaultPersona
}

/** The API connections row's status line (1.11): null `connection` while SillyTavern hasn't reported. */
data class ApiRowStatus(val connection: ApiConnection? = null)

/**
 * The Settings list (1.8b S1). [serverAddress]: the saved server's host and port, null when none
 * is saved. [hasLogin]: a username is saved (the password itself is never exposed).
 */
data class SettingsUiState(
    val defaultPersona: DefaultPersona = DefaultPersona.Checking,
    val apiConnection: ApiRowStatus = ApiRowStatus(),
    val serverAddress: String? = null,
    val hasLogin: Boolean = false,
    val protection: ProtectionStatus = ProtectionStatus.Checking,
    val appVersion: String = ""
)

/** The Settings tab (1.8b): one list of rows, each opening its own page, and a footer. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    serverConfig: ServerConfigRepository,
    personas: PersonaRepository,
    lease: LeaseRepository,
    apiConnections: ApiConnectionRepository
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> =
        combine(
            serverConfig.observe(),
            personas.personas,
            lease.protectionStatus,
            apiConnections.connection
        ) { config, list, protection, connection ->
            settingsUiState(config, list, protection, BuildConfig.VERSION_NAME, connection)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            SettingsUiState(appVersion = BuildConfig.VERSION_NAME)
        )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

internal fun settingsUiState(
    config: ServerConfig?,
    personas: List<Persona>?,
    protection: ProtectionStatus,
    appVersion: String,
    connection: ApiConnection? = null
) = SettingsUiState(
    defaultPersona = when {
        personas == null -> DefaultPersona.Checking
        else -> personas.firstOrNull { it.isDefault }?.let { DefaultPersona.Named(it.name) } ?: DefaultPersona.None
    },
    apiConnection = ApiRowStatus(connection),
    serverAddress = config?.baseUrl?.substringAfter("://"),
    hasLogin = config?.username != null,
    protection = protection,
    appVersion = appVersion
)
