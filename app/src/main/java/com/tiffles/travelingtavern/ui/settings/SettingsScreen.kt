package com.tiffles.travelingtavern.ui.settings

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.session.ProjectLinks
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.ui.apiconnections.components.statusText
import com.tiffles.travelingtavern.ui.apiconnections.previewConnection
import com.tiffles.travelingtavern.ui.components.openInBrowser
import com.tiffles.travelingtavern.ui.settings.components.SettingsFooter
import com.tiffles.travelingtavern.ui.settings.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.settings.components.SettingsRow
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The Settings tab (1.8b): large rows in three groups (You, Connection, SillyTavern; S1), each
 * opening its own page, and a quiet footer. The tab's label lives only in `R.string.tab_settings`.
 */
@Composable
fun SettingsScreen(
    onOpenPersonas: () -> Unit,
    onOpenApiConnections: () -> Unit,
    onOpenServer: () -> Unit,
    onOpenProtection: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    onOpenLicenses: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    SettingsContent(
        uiState = uiState,
        onOpenPersonas = onOpenPersonas,
        onOpenApiConnections = onOpenApiConnections,
        onOpenServer = onOpenServer,
        onOpenProtection = onOpenProtection,
        onOpenFullSillyTavern = onOpenFullSillyTavern,
        onOpenLicenses = onOpenLicenses,
        onOpenSource = { context.openInBrowser(ProjectLinks.APP_SOURCE_URL) },
        modifier = modifier
    )
}

/** Stateless: the grouped Settings rows (S1, S15) and the footer (S4). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onOpenPersonas: () -> Unit,
    onOpenApiConnections: () -> Unit,
    onOpenServer: () -> Unit,
    onOpenProtection: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenSource: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_settings)) }) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
        ) {
            YouGroup(uiState, onOpenPersonas)
            ConnectionGroup(uiState, onOpenApiConnections, onOpenServer)
            SillyTavernGroup(uiState, onOpenProtection, onOpenFullSillyTavern)
            SettingsFooter(
                appVersion = uiState.appVersion,
                onOpenLicenses = onOpenLicenses,
                onOpenSource = onOpenSource,
                modifier = Modifier.padding(top = 24.dp)
            )
        }
    }
}

/** You (S1): Personas. The first group, so no space above its header. */
@Composable
private fun YouGroup(uiState: SettingsUiState, onOpenPersonas: () -> Unit) {
    SettingsGroupHeader(text = stringResource(R.string.settings_group_you), first = true)
    SettingsRow(
        icon = R.drawable.ic_person_outline,
        title = stringResource(R.string.settings_personas),
        status = personaStatus(uiState.defaultPersona),
        onClick = onOpenPersonas
    )
}

/** Connection (S1): API connections (with its status icon, S15) and Server. */
@Composable
private fun ConnectionGroup(uiState: SettingsUiState, onOpenApiConnections: () -> Unit, onOpenServer: () -> Unit) {
    SettingsGroupHeader(text = stringResource(R.string.settings_group_connection))
    SettingsRow(
        icon = R.drawable.ic_cable,
        title = stringResource(R.string.api_title),
        status = apiStatus(uiState.apiConnection),
        onClick = onOpenApiConnections,
        statusIcon = apiIcon(uiState.apiConnection)
    )
    SettingsRow(
        icon = R.drawable.ic_dns,
        title = stringResource(R.string.settings_server),
        status = serverStatus(uiState.serverAddress, uiState.hasLogin),
        onClick = onOpenServer
    )
}

/** SillyTavern (S1): Overwrite protection (with its status icon, S15) and the escape hatch last. */
@Composable
private fun SillyTavernGroup(uiState: SettingsUiState, onOpenProtection: () -> Unit, onOpenFullSillyTavern: () -> Unit) {
    SettingsGroupHeader(text = stringResource(R.string.settings_group_sillytavern))
    SettingsRow(
        icon = R.drawable.ic_shield,
        title = stringResource(R.string.protection_title),
        status = protectionRowStatus(uiState.protection),
        onClick = onOpenProtection,
        statusIcon = protectionIcon(uiState.protection)
    )
    SettingsRow(
        icon = R.drawable.ic_tune,
        title = stringResource(R.string.settings_open_full),
        status = stringResource(R.string.settings_open_full_detail),
        onClick = onOpenFullSillyTavern
    )
}

/** "Connected · {model}" / "Not checked · {model}" / "Not connected"; "Checking SillyTavern…" until it reports. */
@Composable
private fun apiStatus(row: ApiRowStatus): String {
    val connection = row.connection ?: return stringResource(R.string.settings_checking)
    return statusText(connection.status, connection.model)
}

@Composable
private fun personaStatus(persona: DefaultPersona): String = when (persona) {
    DefaultPersona.Checking -> stringResource(R.string.settings_checking)
    DefaultPersona.None -> stringResource(R.string.settings_personas_no_default)
    is DefaultPersona.Named -> stringResource(R.string.settings_personas_default, persona.name)
}

/** The saved address, plus " · Login saved" when a username is saved (never the password). */
@Composable
private fun serverStatus(address: String?, hasLogin: Boolean): String = when {
    address == null -> stringResource(R.string.settings_no_server)
    hasLogin -> stringResource(R.string.settings_server_login_saved, address)
    else -> address
}

/** The row's status line (S7); the version part is left out when the extension didn't report one. */
@Composable
private fun protectionRowStatus(status: ProtectionStatus): String = when (status) {
    is ProtectionStatus.Off -> stringResource(R.string.protection_row_off)
    ProtectionStatus.Checking -> stringResource(R.string.protection_checking)
    is ProtectionStatus.Known -> knownRowStatus(status.protection)
}

@Composable
private fun knownRowStatus(protection: Protection): String {
    val version = protection.extensionVersion
    return when (protection.extension) {
        ExtensionState.NotInstalled -> stringResource(R.string.protection_not_installed)
        ExtensionState.UpdateAvailable -> if (version != null) {
            stringResource(R.string.protection_row_update_available, version)
        } else {
            stringResource(R.string.protection_update_available)
        }
        ExtensionState.AppUpdateNeeded -> stringResource(R.string.protection_update_app)
        ExtensionState.Installed -> if (version != null) {
            stringResource(R.string.protection_on_version, version)
        } else {
            stringResource(R.string.protection_on)
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsContentOkPreview() {
    SettingsPreview(
        apiConnection = ApiRowStatus(previewConnection()),
        protection = ProtectionStatus.Known(
            Protection(ExtensionState.Installed, extensionVersion = "0.2.0", untestedServer = false, stVersion = "1.19.1")
        )
    )
}

/** Off (API not connected, protection off on this phone) and Problem (extension not installed) are two rows. */
@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsContentOffAndProblemPreview() {
    SettingsPreview(
        apiConnection = ApiRowStatus(previewConnection(connected = false)),
        protection = ProtectionStatus.Known(
            Protection(ExtensionState.NotInstalled, extensionVersion = null, untestedServer = false, stVersion = "1.19.1")
        )
    )
}

@Composable
private fun SettingsPreview(apiConnection: ApiRowStatus, protection: ProtectionStatus) {
    TravelingTavernTheme {
        SettingsContent(
            uiState = SettingsUiState(
                defaultPersona = DefaultPersona.Named("Sam"),
                apiConnection = apiConnection,
                serverAddress = "192.0.2.1:8000",
                hasLogin = true,
                protection = protection,
                appVersion = "0.1.28"
            ),
            onOpenPersonas = {},
            onOpenApiConnections = {},
            onOpenServer = {},
            onOpenProtection = {},
            onOpenFullSillyTavern = {},
            onOpenLicenses = {},
            onOpenSource = {}
        )
    }
}
