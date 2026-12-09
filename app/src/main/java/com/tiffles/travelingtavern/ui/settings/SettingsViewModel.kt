package com.tiffles.travelingtavern.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.BuildConfig
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import com.tiffles.travelingtavern.domain.repository.LeaseRepository
import com.tiffles.travelingtavern.domain.repository.PersonaRepository
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The Personas row's status line. */
sealed interface DefaultPersona {
    /** SillyTavern hasn't reported the persona list yet. */
    data object Checking : DefaultPersona

    data object None : DefaultPersona

    data class Named(val name: String) : DefaultPersona
}

/** The API connections row's status line: null `connection` while SillyTavern hasn't reported. */
data class ApiRowStatus(val connection: ApiConnection? = null)

/**
 * The Settings list. [serverAddress]: the saved server's host and port, null when none
 * is saved. [hasLogin]: a username is saved (the password itself is never exposed).
 * [sillyTavernUnavailable]: the page failed to load, so the rows SillyTavern reports
 * (Personas, API connections, Overwrite protection) say so instead of checking forever.
 */
data class SettingsUiState(
    val defaultPersona: DefaultPersona = DefaultPersona.Checking,
    val apiConnection: ApiRowStatus = ApiRowStatus(),
    val serverAddress: String? = null,
    val hasLogin: Boolean = false,
    val protection: ProtectionStatus = ProtectionStatus.Checking,
    val sillyTavernUnavailable: Boolean = false,
    val appVersion: String = ""
)

/** The Settings tab: one list of rows, each opening its own page, and a footer. */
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
            apiConnections.connection,
            personas.pageState
        ) { config, list, protection, connection, page ->
            settingsUiState(config, list, protection, BuildConfig.VERSION_NAME, connection, page)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT),
            SettingsUiState(appVersion = BuildConfig.VERSION_NAME)
        )

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}

internal fun settingsUiState(
    config: ServerConfig?,
    personas: List<Persona>?,
    protection: ProtectionStatus,
    appVersion: String,
    connection: ApiConnection? = null,
    page: PageState = PageState.Ready
) = SettingsUiState(
    defaultPersona = when {
        personas == null -> DefaultPersona.Checking
        else -> personas.firstOrNull { it.isDefault }?.let { DefaultPersona.Named(it.name) } ?: DefaultPersona.None
    },
    apiConnection = ApiRowStatus(connection),
    serverAddress = config?.baseUrl?.substringAfter("://"),
    hasLogin = config?.username != null,
    protection = protection,
    sillyTavernUnavailable = page is PageState.Error,
    appVersion = appVersion
)
