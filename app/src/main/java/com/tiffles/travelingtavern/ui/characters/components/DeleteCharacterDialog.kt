package com.tiffles.travelingtavern.ui.characters.components

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Asks before the character [name] and all of its chats are deleted. [canDelete] is false while a reply generates. */
@Composable
fun DeleteCharacterDialog(name: String, isDeleting: Boolean, canDelete: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDeleteDialog(
        title = stringResource(R.string.delete_character_title, name),
        warning = stringResource(R.string.delete_character_warning, name),
        message = stringResource(R.string.delete_character_message),
        confirmLabel = stringResource(R.string.delete_character_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        isWorking = isDeleting,
        canConfirm = canDelete
    )
}

@Preview(name = "Delete character · light", showBackground = true)
@Preview(name = "Delete character · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DeleteCharacterDialogPreview() = TravelingTavernTheme {
    DeleteCharacterDialog("Seraphina", isDeleting = false, canDelete = true, onConfirm = {}, onDismiss = {})
}
