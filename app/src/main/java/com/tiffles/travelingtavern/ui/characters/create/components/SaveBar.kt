package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterError
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterUiState
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The tokens sent with every message, the inline error (if any) and the screen's one filled button: Save,
 * or Start chat under a line that says the character is saved, while nothing was changed since its import.
 */
@Composable
fun SaveBar(uiState: CreateCharacterUiState, onSave: () -> Unit, onStartChat: () -> Unit, onInfo: (CharacterInfo) -> Unit) {
    FormBottomBar {
        AlwaysSentLine(tokens = uiState.alwaysSentTokens, onInfo = onInfo)
        uiState.error?.let { ErrorLine(stringResource(it.text(uiState.isEditing))) }
        if (uiState.showsImported) {
            CharacterSavedLine(uiState.form.name)
            Button(onClick = onStartChat, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_card_start_chat)) }
        } else {
            Button(onClick = onSave, enabled = uiState.canSave, modifier = Modifier.fillMaxWidth()) {
                if (uiState.isSaving) SavingSpinner() else Text(stringResource(R.string.create_character_save))
            }
        }
    }
}

/**
 * While [tokens] is null (still counting, or no count) the number is blank but keeps the room of the
 * last one, so the label doesn't wrap differently and the bar doesn't jump while typing.
 */
@Composable
private fun AlwaysSentLine(tokens: Int?, onInfo: (CharacterInfo) -> Unit) {
    val lastTokens = remember { mutableIntStateOf(0) }
    SideEffect { if (tokens != null) lastTokens.intValue = tokens }
    val shown = tokens ?: lastTokens.intValue
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.character_always_sent),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false)
            )
            CharacterInfoIcon(CharacterInfo.AlwaysSent, onInfo)
        }
        Text(
            pluralStringResource(R.plurals.entry_tokens, shown, shown),
            style = MaterialTheme.typography.titleSmall,
            modifier = if (tokens == null) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier
        )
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
    CreateCharacterError.GreetingsNotSaved -> R.string.character_greetings_not_saved
    CreateCharacterError.PictureNotSaved -> R.string.character_picture_not_saved
    CreateCharacterError.PictureAndGreetingsNotSaved -> R.string.character_picture_and_greetings_not_saved
}

private val PROGRESS_SIZE = 20.dp

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SaveBarPreview() {
    TravelingTavernTheme {
        Surface { SaveBar(uiState = CreateCharacterUiState(form = CharacterCard(name = "")), onSave = {}, onStartChat = {}, onInfo = {}) }
    }
}
