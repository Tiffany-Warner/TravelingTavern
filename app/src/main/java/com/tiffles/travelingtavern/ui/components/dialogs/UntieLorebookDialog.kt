package com.tiffles.travelingtavern.ui.components.dialogs

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Asks before a lorebook is untied from a character. [isPrimary]: it is the character's Primary, so
 * a line says that an exported card no longer includes it.
 */
@Composable
fun UntieLorebookDialog(
    lorebookName: String,
    characterName: String,
    isPrimary: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    ConfirmDialog(
        title = stringResource(R.string.lorebook_untie_title, lorebookName, characterName),
        message = stringResource(R.string.lorebook_untie_message),
        confirmLabel = stringResource(R.string.lorebook_untie_action),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        note = if (isPrimary) stringResource(R.string.lorebook_untie_primary_note) else null
    )
}

@Preview(name = "Untie a Primary · light")
@Preview(name = "Untie a Primary · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun UntieLorebookDialogPreview() {
    TravelingTavernTheme {
        UntieLorebookDialog(lorebookName = "Eldoria", characterName = "Seraphina", isPrimary = true, onConfirm = {}, onDismiss = {})
    }
}
