package com.tiffles.travelingtavern.ui.components.dialogs

import android.content.res.Configuration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Asked when Back would throw away what was typed in an editor. Discard leaves; Keep editing,
 * Back and tapping outside stay on the form.
 */
@Composable
fun DiscardChangesDialog(title: String, onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(title) },
        confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(R.string.discard_changes_discard)) } },
        dismissButton = { TextButton(onClick = onKeepEditing) { Text(stringResource(R.string.discard_changes_keep_editing)) } }
    )
}

@Preview(name = "Discard · light")
@Preview(name = "Discard · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DiscardChangesDialogPreview() {
    TravelingTavernTheme {
        DiscardChangesDialog(title = stringResource(R.string.discard_changes_title), onDiscard = {}, onKeepEditing = {})
    }
}
