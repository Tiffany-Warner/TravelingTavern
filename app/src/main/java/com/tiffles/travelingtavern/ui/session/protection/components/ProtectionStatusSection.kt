package com.tiffles.travelingtavern.ui.session.protection.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The protection page's status: one state in `titleLarge`, then the extension's
 * version when it reported one, why an update is needed, and the untested-SillyTavern line.
 * [sillyTavernUnavailable]: the page failed to load; "Not available: SillyTavern isn't loaded" alone.
 */
@Composable
fun ProtectionStatusSection(
    status: ProtectionStatus,
    modifier: Modifier = Modifier,
    sillyTavernUnavailable: Boolean = false
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = if (sillyTavernUnavailable) stringResource(R.string.settings_unavailable) else statusText(status),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        if (sillyTavernUnavailable) return@Column
        val protection = (status as? ProtectionStatus.Known)?.protection ?: return@Column
        protection.extensionVersion?.let { SecondaryText(stringResource(R.string.protection_extension_version, it)) }
        detailText(protection.extension)?.let { SecondaryText(it) }
        untestedText(protection)?.let { SecondaryText(it) }
    }
}

@Composable
private fun SecondaryText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun statusText(status: ProtectionStatus): String = stringResource(
    when (status) {
        is ProtectionStatus.Off ->
            if (status.untilRestart) R.string.protection_page_off_until_restart else R.string.protection_page_off
        ProtectionStatus.Checking -> R.string.protection_checking
        is ProtectionStatus.Known -> when (status.protection.extension) {
            ExtensionState.NotInstalled -> R.string.protection_not_installed
            ExtensionState.UpdateAvailable -> R.string.protection_update_available
            ExtensionState.AppUpdateNeeded -> R.string.protection_update_app
            ExtensionState.Installed -> R.string.protection_on
        }
    }
)

/** What the state means for this phone: why Install, Update or Get the update is offered; nothing when on. */
@Composable
private fun detailText(extension: ExtensionState): String? = when (extension) {
    ExtensionState.UpdateAvailable -> stringResource(R.string.protection_update_available_detail)
    ExtensionState.AppUpdateNeeded -> stringResource(R.string.protection_update_app_detail)
    ExtensionState.NotInstalled -> stringResource(R.string.protection_not_installed_detail)
    ExtensionState.Installed -> null
}

@Composable
private fun untestedText(protection: Protection): String? = when {
    !protection.untestedServer -> null
    protection.stVersion != null -> stringResource(R.string.protection_untested, protection.stVersion)
    else -> stringResource(R.string.protection_untested_unknown)
}

@Preview(name = "On, untested version", showBackground = true)
@Composable
private fun InstalledUntestedPreview() {
    TravelingTavernTheme {
        Surface {
            ProtectionStatusSection(
                ProtectionStatus.Known(
                    Protection(ExtensionState.Installed, extensionVersion = "0.2.0", untestedServer = true, stVersion = "1.20.0")
                )
            )
        }
    }
}

@Preview(name = "SillyTavern isn't loaded", showBackground = true)
@Composable
private fun UnavailablePreview() {
    TravelingTavernTheme { Surface { ProtectionStatusSection(ProtectionStatus.Checking, sillyTavernUnavailable = true) } }
}

@Preview(name = "Off until restart", showBackground = true)
@Composable
private fun OffPreview() {
    TravelingTavernTheme { Surface { ProtectionStatusSection(ProtectionStatus.Off(untilRestart = true)) } }
}
