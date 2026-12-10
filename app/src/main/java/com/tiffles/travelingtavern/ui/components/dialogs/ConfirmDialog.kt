package com.tiffles.travelingtavern.ui.components.dialogs

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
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
 * [message], an optional second paragraph [note], and a [confirmLabel] button next to Cancel.
 * Not red: the red [ConfirmDeleteDialog] is for deleting something on SillyTavern. Cancel, Back
 * and tapping outside call [onDismiss].
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    note: String? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message)
                note?.let { Text(it) }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.lorebook_cancel)) } }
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
