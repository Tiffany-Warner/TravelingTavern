package com.tiffles.travelingtavern.ui.components.dialogs

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** What the user was doing with an entry that was saved somewhere else since the editor opened it. */
enum class ChangedElsewhere { Saving, Deleting }

/** Asks before [change] goes over the version saved somewhere else. */
@Composable
fun ChangedElsewhereDialog(change: ChangedElsewhere, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val isDeleting = change == ChangedElsewhere.Deleting
    ConfirmDialog(
        title = stringResource(R.string.mb_prompt_changed_title),
        message = stringResource(if (isDeleting) R.string.entry_changed_delete else R.string.entry_changed_save),
        confirmLabel = stringResource(if (isDeleting) R.string.entry_changed_delete_confirm else R.string.mb_prompt_changed_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = isDeleting
    )
}

@Preview(name = "Changed elsewhere · light")
@Preview(name = "Changed elsewhere · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChangedElsewhereDialogPreview() {
    TravelingTavernTheme {
        ChangedElsewhereDialog(ChangedElsewhere.Saving, onConfirm = {}, onDismiss = {})
    }
}
