package com.tiffles.travelingtavern.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.BuildConfig
import com.tiffles.travelingtavern.domain.model.DesktopProtection
import com.tiffles.travelingtavern.domain.model.LeaseStatus
import com.tiffles.travelingtavern.domain.model.ServerConfig
import com.tiffles.travelingtavern.domain.repository.LeaseRepository
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import com.tiffles.travelingtavern.domain.usecase.InstallExtensionUseCase
import com.tiffles.travelingtavern.domain.usecase.UpdateExtensionUseCase
import com.tiffles.travelingtavern.ui.lease.toScrimState
import com.tiffles.travelingtavern.ui.protection.ExtensionActions
import com.tiffles.travelingtavern.ui.protection.ExtensionDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * The Settings tab. [serverUrl]: the saved server, null when none is saved. [hasLogin]: a username is
 * saved (the password itself is never exposed). [protection]: the Desktop protection row (A8),
 * null while not known yet. [dialog]: the install / update flow, null while none runs or while
 * the parked scrim covers the app.
 */
data class SettingsUiState(
    val serverUrl: String? = null,
    val hasLogin: Boolean = false,
    val appVersion: String = "",
    val protection: DesktopProtection? = null,
    val dialog: ExtensionDialog? = null
)

/** The Settings tab (1.8): personas, server, Desktop protection, Advanced, About. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    serverConfig: ServerConfigRepository,
    repository: LeaseRepository,
    installExtension: InstallExtensionUseCase,
    updateExtension: UpdateExtensionUseCase
) : ViewModel() {

    private val actions = ExtensionActions(viewModelScope, { installExtension() }, { updateExtension() })

    val uiState: StateFlow<SettingsUiState> =
        combine(serverConfig.observe(), repository.desktopProtection, actions.dialog, repository.status) {
                config, protection, dialog, status ->
            settingsUiState(config, protection, dialog, status, BuildConfig.VERSION_NAME)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            SettingsUiState(appVersion = BuildConfig.VERSION_NAME)
        )

    fun install() = actions.askInstall()

    fun update() = actions.askUpdate()

    fun confirm() = actions.confirm()

    fun updateInstead() = actions.runUpdate()

    fun dismissDialog() = actions.dismiss()

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

internal fun settingsUiState(
    config: ServerConfig?,
    protection: DesktopProtection?,
    dialog: ExtensionDialog?,
    status: LeaseStatus,
    appVersion: String
) = SettingsUiState(
    serverUrl = config?.baseUrl,
    hasLogin = config?.username != null,
    appVersion = appVersion,
    protection = protection,
    dialog = if (status.toScrimState() != null) null else dialog
)
