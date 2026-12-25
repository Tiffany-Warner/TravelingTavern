package com.tiffles.travelingtavern.ui.components.dialogs

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Asks for one name. [error] is the line under the field, red unless [isQuietError]. While [busy] the field is
 * locked and nothing closes the dialog; [busyLabel] then shows a spinner in place of [confirmLabel], read by
 * TalkBack as this text.
 */
@Composable
fun NameDialog(
    title: String,
    name: String,
    confirmLabel: String,
    canConfirm: Boolean,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    error: String? = null,
    isQuietError: Boolean = false,
    busy: Boolean = false,
    busyLabel: String? = null
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                label = { Text(stringResource(R.string.name_dialog_name)) },
                supportingText = error?.let { { Text(it) } },
                isError = error != null && !isQuietError,
                singleLine = true,
                readOnly = busy,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = canConfirm && !busy) {
                if (busy && busyLabel != null) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp).semantics { contentDescription = busyLabel }
                    )
                } else {
                    Text(confirmLabel)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.name_dialog_cancel)) } }
    )
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NameDialogPreview() {
    TravelingTavernTheme {
        NameDialog("Rename preset", "Evening Stories", "Save", canConfirm = false, {}, {}, {}, error = "You already have a preset with this name.")
    }
}

@Preview(name = "Saving", showBackground = true)
@Composable
private fun NameDialogBusyPreview() {
    TravelingTavernTheme {
        NameDialog("Rename preset", "Evening Stories", "Save", canConfirm = true, {}, {}, {}, busy = true, busyLabel = "Saving…")
    }
}
