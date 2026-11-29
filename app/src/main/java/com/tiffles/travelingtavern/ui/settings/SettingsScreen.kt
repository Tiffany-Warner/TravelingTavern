package com.tiffles.travelingtavern.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.util.Log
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
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.DesktopProtection
import com.tiffles.travelingtavern.domain.model.ExtensionState
import com.tiffles.travelingtavern.domain.model.ProjectLinks
import com.tiffles.travelingtavern.ui.settings.components.DesktopProtectionRow
import com.tiffles.travelingtavern.ui.settings.components.SettingsRow
import com.tiffles.travelingtavern.ui.settings.components.SettingsSectionHeader
import com.tiffles.travelingtavern.ui.protection.components.ExtensionDialogs
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The Me tab (1.8): Personas, Server, Desktop protection (A8), Advanced and About. The tab's
 * label lives only in `R.string.tab_settings`, so renaming the tab is a one-string change.
 */
@Composable
fun SettingsScreen(
    onOpenPersonas: () -> Unit,
    onChangeServer: () -> Unit,
    onOpenAdvanced: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    SettingsContent(
        uiState = uiState,
        onOpenPersonas = onOpenPersonas,
        onChangeServer = onChangeServer,
        onOpenAdvanced = onOpenAdvanced,
        onInstall = viewModel::install,
        onUpdate = viewModel::update,
        onGetAppUpdate = { context.openAppReleases() },
        onConfirm = viewModel::confirm,
        onUpdateInstead = viewModel::updateInstead,
        onDismissDialog = viewModel::dismissDialog,
        modifier = modifier
    )
}

/** Stateless: the Me tab's sections and, while one runs, the install / update dialog. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onOpenPersonas: () -> Unit,
    onChangeServer: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onInstall: () -> Unit,
    onUpdate: () -> Unit,
    onGetAppUpdate: () -> Unit,
    onConfirm: () -> Unit,
    onUpdateInstead: () -> Unit,
    onDismissDialog: () -> Unit,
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
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
        ) {
            SettingsRow(
                title = stringResource(R.string.settings_personas),
                supporting = stringResource(R.string.settings_personas_detail),
                onClick = onOpenPersonas,
                modifier = Modifier.padding(top = 8.dp)
            )
            ServerSection(serverUrl = uiState.serverUrl, hasLogin = uiState.hasLogin, onChangeServer = onChangeServer)
            DesktopProtectionRow(
                protection = uiState.protection,
                onInstall = onInstall,
                onUpdate = onUpdate,
                onGetAppUpdate = onGetAppUpdate,
                modifier = Modifier.padding(top = 24.dp)
            )
            SettingsSectionHeader(stringResource(R.string.settings_advanced))
            SettingsRow(
                title = stringResource(R.string.settings_open_full),
                supporting = stringResource(R.string.settings_open_full_detail),
                onClick = onOpenAdvanced
            )
            SettingsSectionHeader(stringResource(R.string.settings_about))
            SettingsRow(title = stringResource(R.string.settings_version), supporting = uiState.appVersion)
        }
    }
    uiState.dialog?.let {
        ExtensionDialogs(dialog = it, onConfirm = onConfirm, onUpdateInstead = onUpdateInstead, onDismiss = onDismissDialog)
    }
}

/** The saved address and whether a login is saved (never the password), then Change server. */
@Composable
private fun ServerSection(serverUrl: String?, hasLogin: Boolean, onChangeServer: () -> Unit) {
    SettingsSectionHeader(stringResource(R.string.settings_server))
    SettingsRow(
        title = serverUrl ?: stringResource(R.string.settings_no_server),
        supporting = stringResource(if (hasLogin) R.string.settings_login_saved else R.string.settings_no_login)
    )
    SettingsRow(title = stringResource(R.string.settings_change_server), onClick = onChangeServer)
}

/** The app's GitHub Releases page (none before 1.0.0) in the browser. */
private fun Context.openAppReleases() {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, ProjectLinks.APP_RELEASES_URL.toUri()))
    } catch (e: ActivityNotFoundException) {
        Log.w("SettingsScreen", "No app to open the releases page", e)
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsContentPreview() {
    TravelingTavernTheme {
        SettingsContent(
            uiState = SettingsUiState(
                serverUrl = "http://192.0.2.1:8000",
                hasLogin = true,
                appVersion = "0.1.24",
                protection = DesktopProtection(ExtensionState.UpdateAvailable, untestedServer = false, stVersion = "1.19.1")
            ),
            onOpenPersonas = {},
            onChangeServer = {},
            onOpenAdvanced = {},
            onInstall = {},
            onUpdate = {},
            onGetAppUpdate = {},
            onConfirm = {},
            onUpdateInstead = {},
            onDismissDialog = {}
        )
    }
}
