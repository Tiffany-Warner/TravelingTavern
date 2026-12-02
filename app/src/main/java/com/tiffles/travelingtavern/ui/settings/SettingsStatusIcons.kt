package com.tiffles.travelingtavern.ui.settings

import com.tiffles.travelingtavern.domain.model.apiconnections.ApiStatus
import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.ui.settings.components.RowStatusIcon

/**
 * The Overwrite protection row's status icon (1.8b S15). An update available still protects, so
 * it is Ok (the status line says an update is available); turned off on purpose is Off (grey);
 * only states the user has to fix are a Problem. No icon until the status is known.
 */
fun protectionIcon(status: ProtectionStatus): RowStatusIcon? = when (status) {
    ProtectionStatus.Checking -> null
    is ProtectionStatus.Off -> RowStatusIcon.Off
    is ProtectionStatus.Known -> when (status.protection.extension) {
        ExtensionState.Installed, ExtensionState.UpdateAvailable -> RowStatusIcon.Ok
        ExtensionState.NotInstalled, ExtensionState.AppUpdateNeeded -> RowStatusIcon.Problem
    }
}

/**
 * The API connections row's status icon (1.8b S15). Not connected is grey, not a failure: the
 * status line already says it. No icon until SillyTavern reports the connection.
 */
fun apiIcon(row: ApiRowStatus): RowStatusIcon? = when (row.connection?.status) {
    null -> null
    ApiStatus.Connected -> RowStatusIcon.Ok
    ApiStatus.NotChecked, ApiStatus.NotConnected -> RowStatusIcon.Off
}
