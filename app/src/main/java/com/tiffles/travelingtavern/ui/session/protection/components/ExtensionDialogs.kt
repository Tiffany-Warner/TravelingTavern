package com.tiffles.travelingtavern.ui.session.protection.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.session.ExtensionOutcome
import com.tiffles.travelingtavern.domain.model.session.ProjectLinks
import com.tiffles.travelingtavern.ui.session.protection.ExtensionDialog
import com.tiffles.travelingtavern.ui.session.protection.ExtensionWork
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The extension install / update dialogs (A8) and the uninstall results (1.8b S9), one per [dialog] state. Stateless: [onConfirm]
 * runs what a confirmation asked about, [onUpdateInstead] is "Already installed"'s Update,
 * [onDismiss] closes (ignored while working).
 */
@Composable
fun ExtensionDialogs(
    dialog: ExtensionDialog,
    onConfirm: () -> Unit,
    onUpdateInstead: () -> Unit,
    onDismiss: () -> Unit
) {
    when (dialog) {
        ExtensionDialog.ConfirmInstall -> ConfirmDialog(
            title = stringResource(R.string.protection_confirm_install_title),
            text = stringResource(R.string.protection_confirm_install_text),
            confirmLabel = stringResource(R.string.protection_install),
            onConfirm = onConfirm,
            onDismiss = onDismiss
        )
        ExtensionDialog.ConfirmUpdate -> ConfirmDialog(
            title = stringResource(R.string.protection_confirm_update_title),
            text = stringResource(R.string.protection_confirm_update_text),
            confirmLabel = stringResource(R.string.protection_update),
            onConfirm = onConfirm,
            onDismiss = onDismiss
        )
        ExtensionDialog.ConfirmUninstall -> ConfirmUninstallDialog(onConfirm = onConfirm, onDismiss = onDismiss)
        is ExtensionDialog.Working -> WorkingDialog(work = dialog.work)
        is ExtensionDialog.Done -> ResultDialog(outcome = dialog.outcome, onUpdateInstead = onUpdateInstead, onDismiss = onDismiss)
    }
}

@Composable
private fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { Button(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.protection_cancel)) } }
    )
}

/**
 * Uninstall asks every time (1.8b S9). Its button is an error-colored text button, so it can't be
 * mistaken for the safe Install / Update confirmations.
 */
@Composable
private fun ConfirmUninstallDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.protection_confirm_uninstall_title)) },
        text = { Text(stringResource(R.string.protection_confirm_uninstall_text)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text(stringResource(R.string.protection_uninstall))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.protection_cancel)) } }
    )
}

/** While SillyTavern clones, pulls or deletes: no buttons, can't be dismissed. */
@Composable
private fun WorkingDialog(work: ExtensionWork) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                Text(
                    stringResource(
                        when (work) {
                            ExtensionWork.Install -> R.string.protection_installing
                            ExtensionWork.Update -> R.string.protection_updating
                            ExtensionWork.Uninstall -> R.string.protection_uninstalling
                        }
                    )
                )
            }
        },
        confirmButton = {}
    )
}

@Composable
private fun ResultDialog(outcome: ExtensionOutcome, onUpdateInstead: () -> Unit, onDismiss: () -> Unit) {
    when (outcome) {
        ExtensionOutcome.Installed ->
            MessageDialog(title = R.string.protection_installed_title, text = R.string.protection_reload_other_devices, onDismiss = onDismiss)
        ExtensionOutcome.Updated ->
            MessageDialog(title = R.string.protection_updated_title, text = R.string.protection_reload_other_devices, onDismiss = onDismiss)
        ExtensionOutcome.UpToDate ->
            MessageDialog(title = null, text = R.string.protection_up_to_date, onDismiss = onDismiss)
        ExtensionOutcome.UpdateFailed ->
            MessageDialog(title = R.string.protection_update_failed_title, text = R.string.protection_update_failed_text, onDismiss = onDismiss)
        ExtensionOutcome.InstallFailed -> InstallFailedDialog(onDismiss)
        ExtensionOutcome.Uninstalled ->
            MessageDialog(title = R.string.protection_uninstalled_title, text = R.string.protection_uninstalled_text, onDismiss = onDismiss)
        ExtensionOutcome.UninstallNotFound ->
            MessageDialog(title = null, text = R.string.protection_uninstall_not_found, onDismiss = onDismiss)
        ExtensionOutcome.UninstallFailed -> MessageDialog(
            title = R.string.protection_uninstall_failed_title,
            text = R.string.protection_uninstall_failed_text,
            onDismiss = onDismiss
        )
        ExtensionOutcome.AlreadyInstalled -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.protection_already_installed_title)) },
            text = { Text(stringResource(R.string.protection_already_installed_text)) },
            confirmButton = { Button(onClick = onUpdateInstead) { Text(stringResource(R.string.protection_update)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.protection_cancel)) } }
        )
        // Never shown: a refused call closes the dialog (the pre-check's own handling applies).
        ExtensionOutcome.Refused -> Unit
    }
}

/** A result with an OK button. [title] and [text] are string resources; [title] null shows none. */
@Composable
private fun MessageDialog(@StringRes title: Int?, @StringRes text: Int, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = title?.let { { Text(stringResource(it)) } },
        text = { Text(stringResource(text)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.protection_ok)) } }
    )
}

/** The repo address as selectable text, for SillyTavern's Install extension on the computer (A8). */
@Composable
private fun InstallFailedDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.protection_install_failed_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.protection_install_failed_text))
                SelectionContainer {
                    // Plain text color: it can be selected and copied, not tapped, so it mustn't look like a link.
                    Text(
                        text = ProjectLinks.EXTENSION_REPO_URL,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.protection_ok)) } }
    )
}

@Preview(name = "Confirm install", showBackground = true)
@Composable
private fun ConfirmInstallPreview() {
    TravelingTavernTheme { ExtensionDialogs(ExtensionDialog.ConfirmInstall, {}, {}, {}) }
}

@Preview(name = "Confirm uninstall", showBackground = true)
@Composable
private fun ConfirmUninstallPreview() {
    TravelingTavernTheme { ExtensionDialogs(ExtensionDialog.ConfirmUninstall, {}, {}, {}) }
}

@Preview(name = "Working", showBackground = true)
@Composable
private fun WorkingPreview() {
    TravelingTavernTheme { ExtensionDialogs(ExtensionDialog.Working(ExtensionWork.Install), {}, {}, {}) }
}

@Preview(name = "Install failed", showBackground = true)
@Composable
private fun InstallFailedPreview() {
    TravelingTavernTheme { ExtensionDialogs(ExtensionDialog.Done(ExtensionOutcome.InstallFailed), {}, {}, {}) }
}

@Preview(name = "Update failed", showBackground = true)
@Composable
private fun UpdateFailedPreview() {
    TravelingTavernTheme { ExtensionDialogs(ExtensionDialog.Done(ExtensionOutcome.UpdateFailed), {}, {}, {}) }
}
