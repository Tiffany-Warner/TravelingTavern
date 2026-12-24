package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterField
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Opens and closes the fields most people leave alone. Closed, its line names those that are filled
 * in, so nothing on a card stays unseen; with none filled in it says what is inside.
 */
@Composable
fun MoreOptionsRow(form: CharacterCard, open: Boolean, onToggle: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
        Row(
            modifier = Modifier
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(if (open) R.string.character_more_close else R.string.character_more_open),
                    onClick = onToggle
                )
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.character_more_options), style = MaterialTheme.typography.titleMedium)
                if (!open) {
                    Text(form.moreOptionsLine(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
    }
}

@Composable
private fun CharacterCard.moreOptionsLine(): String {
    val filled = filledMoreOptions().map { stringResource(it) }
    return if (filled.isEmpty()) stringResource(R.string.character_more_options_empty)
    else filled.joinToString().replaceFirstChar { it.uppercase() }
}

/** The names of the More options that hold text, in the form's order. */
@StringRes
private fun CharacterCard.filledMoreOptions(): List<Int> = listOf(
    personality to R.string.character_more_personality,
    reminder to R.string.character_more_reminder,
    startInstructions + endInstructions to R.string.character_more_instructions,
    notes to R.string.character_more_notes,
    tags to R.string.character_more_tags,
    madeBy to R.string.character_more_made_by,
    version to R.string.character_more_version
).filter { (text, _) -> text.isNotBlank() }.map { (_, name) -> name }

/** What is folded under [MoreOptionsRow]. */
@Composable
fun MoreOptions(uiState: CreateCharacterUiState, onFormChange: (CharacterCard) -> Unit, onInfo: (CharacterInfo) -> Unit) {
    val form = uiState.form
    val readOnly = uiState.isSaving
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        CharacterTextField(
            label = stringResource(R.string.character_personality),
            value = form.personality,
            onValueChange = { onFormChange(form.copy(personality = it)) },
            readOnly = readOnly,
            minLines = 1,
            onInfo = onInfo,
            hint = stringResource(R.string.character_personality_hint),
            tokens = uiState.tokensIn(CharacterField.Personality)
        )
        ReminderFields(uiState, onFormChange, onInfo)
        InstructionFields(uiState, onFormChange, onInfo)
        AboutFields(uiState, onFormChange, onInfo)
    }
}

@Composable
private fun ReminderFields(uiState: CreateCharacterUiState, onFormChange: (CharacterCard) -> Unit, onInfo: (CharacterInfo) -> Unit) {
    val form = uiState.form
    CharacterTextField(
        label = stringResource(R.string.character_reminder),
        value = form.reminder,
        onValueChange = { onFormChange(form.copy(reminder = it)) },
        readOnly = uiState.isSaving,
        minLines = SHORT_TEXT_LINES,
        onInfo = onInfo,
        hint = stringResource(R.string.character_reminder_hint),
        tokens = uiState.tokensIn(CharacterField.Reminder),
        info = CharacterInfo.Reminder
    )
    ReminderDepthRow(
        depth = form.reminderDepth,
        onDepthChange = { onFormChange(form.copy(reminderDepth = it)) },
        readOnly = uiState.isSaving,
        onInfo = onInfo
    )
    ReminderFromRow(
        from = form.reminderFrom,
        onFromChange = { onFormChange(form.copy(reminderFrom = it)) },
        enabled = !uiState.isSaving,
        onInfo = onInfo
    )
}

@Composable
private fun InstructionFields(uiState: CreateCharacterUiState, onFormChange: (CharacterCard) -> Unit, onInfo: (CharacterInfo) -> Unit) {
    val form = uiState.form
    FormSectionHeader(stringResource(R.string.character_section_instructions))
    InstructionsWarning()
    CharacterTextField(
        label = stringResource(R.string.character_start_instructions),
        value = form.startInstructions,
        onValueChange = { onFormChange(form.copy(startInstructions = it)) },
        readOnly = uiState.isSaving,
        minLines = SHORT_TEXT_LINES,
        onInfo = onInfo,
        hint = stringResource(R.string.character_start_instructions_hint),
        tokens = uiState.tokensIn(CharacterField.StartInstructions),
        info = CharacterInfo.StartInstructions,
        placeholder = stringResource(R.string.character_instructions_placeholder)
    )
    CharacterTextField(
        label = stringResource(R.string.character_end_instructions),
        value = form.endInstructions,
        onValueChange = { onFormChange(form.copy(endInstructions = it)) },
        readOnly = uiState.isSaving,
        minLines = SHORT_TEXT_LINES,
        onInfo = onInfo,
        hint = stringResource(R.string.character_end_instructions_hint),
        tokens = uiState.tokensIn(CharacterField.EndInstructions),
        info = CharacterInfo.EndInstructions,
        placeholder = stringResource(R.string.character_instructions_placeholder)
    )
}

@Composable
private fun InstructionsWarning() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Outlined.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            stringResource(R.string.character_instructions_warning),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/** For the user's own bookkeeping: none of it reaches the AI, so there are no counts and no name buttons. */
@Composable
private fun AboutFields(uiState: CreateCharacterUiState, onFormChange: (CharacterCard) -> Unit, onInfo: (CharacterInfo) -> Unit) {
    val form = uiState.form
    val readOnly = uiState.isSaving
    FormSectionHeader(stringResource(R.string.character_section_about))
    CharacterTextField(
        label = stringResource(R.string.character_notes),
        value = form.notes,
        onValueChange = { onFormChange(form.copy(notes = it)) },
        readOnly = readOnly,
        minLines = SHORT_TEXT_LINES,
        onInfo = onInfo,
        offersNames = false
    )
    ShortTextField(
        label = stringResource(R.string.character_tags),
        value = form.tags,
        onValueChange = { onFormChange(form.copy(tags = it)) },
        readOnly = readOnly,
        hint = stringResource(R.string.character_tags_hint)
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ShortTextField(
            label = stringResource(R.string.character_made_by),
            value = form.madeBy,
            onValueChange = { onFormChange(form.copy(madeBy = it)) },
            readOnly = readOnly,
            modifier = Modifier.weight(1f)
        )
        ShortTextField(
            label = stringResource(R.string.character_version),
            value = form.version,
            onValueChange = { onFormChange(form.copy(version = it)) },
            readOnly = readOnly,
            modifier = Modifier.weight(1f)
        )
    }
}

private const val SHORT_TEXT_LINES = 2

@Preview(name = "Light", showBackground = true, heightDp = 1300)
@Preview(name = "Dark", showBackground = true, heightDp = 1300, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MoreOptionsPreview() {
    val form = CharacterCard(reminder = "{{char}} avoids talking about the city.", tags = "cozy, slice of life", version = "1.0")
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                MoreOptionsRow(form = form, open = false, onToggle = {})
                MoreOptions(uiState = CreateCharacterUiState(form = form), onFormChange = {}, onInfo = {})
            }
        }
    }
}
