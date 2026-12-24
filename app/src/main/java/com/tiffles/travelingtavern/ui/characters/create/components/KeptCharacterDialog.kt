package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.window.DialogProperties
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Asks about the unsaved character found on the phone, called [name] (blank when it has none).
 * Tapping outside does nothing; Back calls [onLeave], which chooses neither.
 */
@Composable
fun KeptCharacterDialog(name: String, onContinue: () -> Unit, onStartOver: () -> Unit, onLeave: () -> Unit) {
    AlertDialog(
        onDismissRequest = onLeave,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.create_character_kept_title)) },
        text = {
            Text(
                if (name.isBlank()) stringResource(R.string.create_character_kept_message_unnamed)
                else stringResource(R.string.create_character_kept_message, name.trim())
            )
        },
        confirmButton = { TextButton(onClick = onContinue) { Text(stringResource(R.string.create_character_kept_continue)) } },
        dismissButton = { TextButton(onClick = onStartOver) { Text(stringResource(R.string.create_character_kept_start_over)) } }
    )
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun KeptCharacterDialogPreview() {
    TravelingTavernTheme { KeptCharacterDialog(name = "Juniper Hale", onContinue = {}, onStartOver = {}, onLeave = {}) }
}
