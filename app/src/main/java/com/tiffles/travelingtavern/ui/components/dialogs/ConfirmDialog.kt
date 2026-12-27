package com.tiffles.travelingtavern.ui.components.dialogs

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * A plain confirmation for a removal that deletes nothing (untying a lorebook, for one): [title],
 * [message] (null when the title says it all), an optional second paragraph [note], and a [confirmLabel] button next to Cancel.
 * Not red: the red [ConfirmDeleteDialog] is for deleting something on SillyTavern. [destructive] makes
 * only the button red, for text that isn't on SillyTavern yet but can't be got back. [dismissLabel] in place of Cancel. It, Back
 * and tapping outside call [onDismiss].
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    note: String? = null,
    destructive: Boolean = false,
    dismissLabel: String = stringResource(R.string.lorebook_cancel)
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = message?.let {
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(it)
                    note?.let { Text(it) }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = if (destructive) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                else ButtonDefaults.textButtonColors()
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissLabel) } }
    )
}

@Preview(name = "Confirm · light")
@Preview(name = "Confirm · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ConfirmDialogPreview() {
    TravelingTavernTheme {
        ConfirmDialog(
            title = "Untie Eldoria from Seraphina?",
            message = "The lorebook itself is kept.",
            confirmLabel = "Untie",
            onConfirm = {},
            onDismiss = {}
        )
    }
}
