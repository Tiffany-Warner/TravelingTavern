package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterError
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The tokens sent with every message, the inline error (if any) and the screen's one filled button,
 * riding above the keyboard.
 */
@Composable
fun SaveBar(uiState: CreateCharacterUiState, onSave: () -> Unit, onInfo: (CharacterInfo) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().imePadding()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AlwaysSentLine(tokens = uiState.alwaysSentTokens, onInfo = onInfo)
            uiState.error?.let { error ->
                Text(
                    text = stringResource(error.text(uiState.isEditing)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Button(onClick = onSave, enabled = uiState.canSave, modifier = Modifier.fillMaxWidth()) {
                if (uiState.isSaving) SavingSpinner() else Text(stringResource(R.string.create_character_save))
            }
        }
    }
}

/** The line stays while [tokens] is null (still counting, or no count), so the bar doesn't jump while typing. */
@Composable
private fun AlwaysSentLine(tokens: Int?, onInfo: (CharacterInfo) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.character_always_sent),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false)
        )
        CharacterInfoIcon(CharacterInfo.AlwaysSent, onInfo)
        tokens?.let {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Text(pluralStringResource(R.plurals.entry_tokens, it, it), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
private fun SavingSpinner() {
    val saving = stringResource(R.string.create_character_saving)
    Box(Modifier.semantics { contentDescription = saving }) {
        CircularProgressIndicator(modifier = Modifier.size(PROGRESS_SIZE), strokeWidth = 2.dp)
    }
}

private fun CreateCharacterError.text(isEditing: Boolean): Int = when (this) {
    CreateCharacterError.Failed -> if (isEditing) R.string.edit_character_failed else R.string.create_character_failed
    CreateCharacterError.MaybeSaved -> R.string.create_character_maybe_saved
}

private val PROGRESS_SIZE = 20.dp

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SaveBarPreview() {
    TravelingTavernTheme {
        Surface { SaveBar(uiState = CreateCharacterUiState(form = CharacterCard(name = "")), onSave = {}, onInfo = {}) }
    }
}
