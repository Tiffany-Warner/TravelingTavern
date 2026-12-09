package com.tiffles.travelingtavern.ui.session.protection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.domain.repository.LeaseRepository
import com.tiffles.travelingtavern.domain.usecase.extension.InstallExtensionUseCase
import com.tiffles.travelingtavern.domain.usecase.extension.UninstallExtensionUseCase
import com.tiffles.travelingtavern.domain.usecase.extension.UpdateExtensionUseCase
import com.tiffles.travelingtavern.ui.session.lease.toScrimState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The protection page's filled button, at most one. */
enum class PrimaryAction { Install, Update, GetAppUpdate }

/** The protection page's buttons: [primary] filled, [uninstall] a text button. */
data class ProtectionActions(val primary: PrimaryAction?, val uninstall: Boolean)

/**
 * The Overwrite protection page. [dialog]: the install / update / uninstall flow, null
 * while none runs or while the parked scrim covers the app. [sillyTavernUnavailable]: the page
 * failed to load, so protection can't be checked and nothing can be installed (as the Settings row).
 */
data class ProtectionUiState(
    val status: ProtectionStatus = ProtectionStatus.Checking,
    val actions: ProtectionActions = ProtectionActions(primary = null, uninstall = false),
    val dialog: ExtensionDialog? = null,
    val sillyTavernUnavailable: Boolean = false
)

/** The Overwrite protection page: status, explanation, and Install, Update or Uninstall. */
@HiltViewModel
class ProtectionViewModel @Inject constructor(
    lease: LeaseRepository,
    installExtension: InstallExtensionUseCase,
    updateExtension: UpdateExtensionUseCase,
    uninstallExtension: UninstallExtensionUseCase
) : ViewModel() {

    private val actions =
        ExtensionActions(viewModelScope, { installExtension() }, { updateExtension() }, { uninstallExtension() })

    val uiState: StateFlow<ProtectionUiState> =
        combine(lease.protectionStatus, actions.dialog, lease.status, lease.pageState, ::protectionUiState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), ProtectionUiState())

    fun install() = actions.askInstall()

    fun update() = actions.askUpdate()

    fun uninstall() = actions.askUninstall()

    fun confirm() = actions.confirm()

    fun updateInstead() = actions.runUpdate()

    fun dismissDialog() = actions.dismiss()

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}

internal fun protectionUiState(
    status: ProtectionStatus,
    dialog: ExtensionDialog?,
    leaseStatus: LeaseStatus,
    page: PageState = PageState.Ready
): ProtectionUiState {
    val unavailable = page is PageState.Error
    return ProtectionUiState(
        status = status,
        actions = if (unavailable) ProtectionActions(primary = null, uninstall = false) else protectionActions(status),
        dialog = if (leaseStatus.toScrimState() != null) null else dialog,
        sillyTavernUnavailable = unavailable
    )
}

/** Install when missing, Update or Get the update when versions differ; Uninstall whenever it's installed. */
internal fun protectionActions(status: ProtectionStatus): ProtectionActions {
    val extension = (status as? ProtectionStatus.Known)?.protection?.extension
    val primary = when (extension) {
        ExtensionState.NotInstalled -> PrimaryAction.Install
        ExtensionState.UpdateAvailable -> PrimaryAction.Update
        ExtensionState.AppUpdateNeeded -> PrimaryAction.GetAppUpdate
        ExtensionState.Installed, null -> null
    }
    val installed = extension != null && extension != ExtensionState.NotInstalled
    return ProtectionActions(primary = primary, uninstall = installed)
}
