package com.tiffles.travelingtavern.ui.session.protection

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.tiffles.travelingtavern.ui.components.openInBrowser
import com.tiffles.travelingtavern.ui.session.protection.components.ExtensionDialogs
import com.tiffles.travelingtavern.ui.session.protection.components.ProtectionStatusSection
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Overwrite protection page, from its Settings row. The title is `protection_title`. */
@Composable
fun ProtectionScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProtectionViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    ProtectionContent(
        uiState = uiState,
        onBack = onBack,
        onInstall = viewModel::install,
        onUpdate = viewModel::update,
        onGetAppUpdate = { context.openInBrowser(ProjectLinks.APP_RELEASES_URL) },
        onUninstall = viewModel::uninstall,
        onConfirm = viewModel::confirm,
        onUpdateInstead = viewModel::updateInstead,
        onDismissDialog = viewModel::dismissDialog,
        modifier = modifier
    )
}

/** Stateless: status and explanation on top, the actions at the bottom, and the running dialog. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtectionContent(
    uiState: ProtectionUiState,
    onBack: () -> Unit,
    onInstall: () -> Unit,
    onUpdate: () -> Unit,
    onGetAppUpdate: () -> Unit,
    onUninstall: () -> Unit,
    onConfirm: () -> Unit,
    onUpdateInstead: () -> Unit,
    onDismissDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.protection_back))
                    }
                },
                title = { Text(stringResource(R.string.protection_title)) }
            )
        },
        bottomBar = {
            ProtectionActionsBar(
                actions = uiState.actions,
                onInstall = onInstall,
                onUpdate = onUpdate,
                onGetAppUpdate = onGetAppUpdate,
                onUninstall = onUninstall
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ProtectionStatusSection(uiState.status, sillyTavernUnavailable = uiState.sillyTavernUnavailable)
            Text(stringResource(R.string.protection_explanation_lease), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.protection_explanation_extension), style = MaterialTheme.typography.bodyMedium)
        }
    }
    uiState.dialog?.let {
        ExtensionDialogs(dialog = it, onConfirm = onConfirm, onUpdateInstead = onUpdateInstead, onDismiss = onDismissDialog)
    }
}

/** At most one filled button and an Uninstall text button, within thumb reach; nothing when neither applies. */
@Composable
private fun ProtectionActionsBar(
    actions: ProtectionActions,
    onInstall: () -> Unit,
    onUpdate: () -> Unit,
    onGetAppUpdate: () -> Unit,
    onUninstall: () -> Unit
) {
    if (actions.primary == null && !actions.uninstall) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        actions.primary?.let { primary ->
            val (label, onClick) = when (primary) {
                PrimaryAction.Install -> R.string.protection_install to onInstall
                PrimaryAction.Update -> R.string.protection_update to onUpdate
                PrimaryAction.GetAppUpdate -> R.string.protection_get_app_update to onGetAppUpdate
            }
            Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(label))
            }
        }
        if (actions.uninstall) {
            TextButton(onClick = onUninstall, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.protection_uninstall))
            }
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProtectionContentPreview() {
    val status = ProtectionStatus.Known(
        Protection(ExtensionState.UpdateAvailable, extensionVersion = "0.1.0", untestedServer = false, stVersion = "1.19.1")
    )
    TravelingTavernTheme {
        ProtectionContent(
            uiState = ProtectionUiState(status = status, actions = protectionActions(status)),
            onBack = {},
            onInstall = {},
            onUpdate = {},
            onGetAppUpdate = {},
            onUninstall = {},
            onConfirm = {},
            onUpdateInstead = {},
            onDismissDialog = {}
        )
    }
}
