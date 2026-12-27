package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterField
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.ui.characters.create.CharacterTextList
import com.tiffles.travelingtavern.ui.characters.create.CharacterVoiceRow
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterUiState
import com.tiffles.travelingtavern.ui.components.SpokenLabel
import com.tiffles.travelingtavern.ui.settings.voice.components.voiceLabel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The form's scrolling part: what most people fill in, then the rest folded under More options. */
@Composable
fun CharacterForm(
    uiState: CreateCharacterUiState,
    onFormChange: (CharacterCard) -> Unit,
    onChangePicture: () -> Unit,
    onOpenLorebooks: () -> Unit,
    onOpenList: (CharacterTextList) -> Unit,
    onInfo: (CharacterInfo) -> Unit,
    modifier: Modifier = Modifier,
    onDraft: () -> Unit = {},
    voiceRow: CharacterVoiceRow = CharacterVoiceRow.Hidden,
    onOpenVoice: () -> Unit = {},
    onOpenSettings: (() -> Unit)? = null
) {
    var moreOpen by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        PictureAndName(uiState, onFormChange, onChangePicture, onDraft)
        MainFields(uiState, onFormChange, onOpenList, onInfo)
        // Edit only: a new character has no lorebooks to show until it exists.
        if (uiState.isEditing) {
            Column {
                onOpenSettings?.let { SettingsRow(uiState.original?.name ?: uiState.form.name, enabled = !uiState.isSaving, onClick = it) }
                LorebooksRow(enabled = !uiState.isSaving, onClick = onOpenLorebooks)
                VoiceRow(voiceRow, enabled = !uiState.isSaving, onClick = onOpenVoice)
            }
        }
        MoreOptionsRow(form = uiState.form, open = moreOpen, onToggle = { moreOpen = !moreOpen })
        if (moreOpen) MoreOptions(uiState, onFormChange, onInfo)
    }
}

@Composable
private fun PictureAndName(
    uiState: CreateCharacterUiState,
    onFormChange: (CharacterCard) -> Unit,
    onChangePicture: () -> Unit,
    onDraft: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        CharacterPictureField(
            pictureUri = uiState.pictureUri,
            pictureCrop = uiState.pictureCrop,
            currentPictureUrl = uiState.currentPictureUrl,
            enabled = !uiState.isSaving,
            onChangePicture = onChangePicture
        )
        Column(modifier = Modifier.weight(1f).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ShortTextField(
                label = stringResource(R.string.create_character_name),
                value = uiState.form.name,
                onValueChange = { onFormChange(uiState.form.copy(name = it)) },
                readOnly = uiState.isSaving,
                capitalization = KeyboardCapitalization.Words,
                message = nameMessage(uiState),
                isError = uiState.isNameMissing
            )
            DraftButton(enabled = !uiState.isSaving, onClick = onDraft)
        }
    }
}

@Composable
private fun DraftButton(enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        Icon(painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.draft_title))
    }
}

/** Edit says that a name is needed; Create shows the name SillyTavern will save, if it differs. */
@Composable
private fun nameMessage(uiState: CreateCharacterUiState): String? =
    if (uiState.isNameMissing) stringResource(R.string.edit_character_name_missing)
    else uiState.savedAs?.let { stringResource(R.string.create_character_saved_as, it) }

@Composable
private fun MainFields(
    uiState: CreateCharacterUiState,
    onFormChange: (CharacterCard) -> Unit,
    onOpenList: (CharacterTextList) -> Unit,
    onInfo: (CharacterInfo) -> Unit
) {
    val form = uiState.form
    CharacterTextField(
        label = stringResource(R.string.create_character_description),
        value = form.description,
        onValueChange = { onFormChange(form.copy(description = it)) },
        readOnly = uiState.isSaving,
        minLines = DESCRIPTION_LINES,
        onInfo = onInfo,
        hint = stringResource(R.string.character_description_hint),
        tokens = uiState.tokensIn(CharacterField.Description)
    )
    ChatStartFields(uiState, onFormChange, onOpenList, onInfo)
    FormSectionHeader(stringResource(R.string.character_section_talk))
    TextListRow(CharacterTextList.Examples, form, enabled = !uiState.isSaving, onOpen = onOpenList)
}

@Composable
private fun ChatStartFields(
    uiState: CreateCharacterUiState,
    onFormChange: (CharacterCard) -> Unit,
    onOpenList: (CharacterTextList) -> Unit,
    onInfo: (CharacterInfo) -> Unit
) {
    val form = uiState.form
    FormSectionHeader(stringResource(R.string.character_section_start))
    CharacterTextField(
        label = stringResource(R.string.create_character_first_message),
        value = form.firstMessage,
        onValueChange = { onFormChange(form.copy(firstMessage = it)) },
        readOnly = uiState.isSaving,
        minLines = FIRST_MESSAGE_LINES,
        onInfo = onInfo,
        hint = stringResource(
            if (uiState.isEditing) R.string.edit_character_first_message_hint else R.string.create_character_first_message_hint
        ),
        tokens = uiState.tokensIn(CharacterField.FirstMessage)
    )
    // No row when the card holds something there the app can't read: it could neither show nor save it.
    if (form.otherGreetings != null) {
        TextListRow(CharacterTextList.Greetings, form, enabled = !uiState.isSaving, onOpen = onOpenList)
    }
    CharacterTextField(
        label = stringResource(R.string.character_scenario),
        value = form.scenario,
        onValueChange = { onFormChange(form.copy(scenario = it)) },
        readOnly = uiState.isSaving,
        minLines = SCENARIO_LINES,
        onInfo = onInfo,
        hint = stringResource(R.string.character_scenario_hint),
        tokens = uiState.tokensIn(CharacterField.Scenario)
    )
}

/** A quiet header above a group of fields. */
@Composable
fun FormSectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() }
    )
}

/** A one-line field under its own [label], with a [message] under the box. */
@Composable
fun ShortTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    readOnly: Boolean,
    modifier: Modifier = Modifier,
    hint: String? = null,
    message: String? = null,
    isError: Boolean = false,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldHeader(label = label, hint = hint, onInfo = {})
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            prefix = { SpokenLabel(label) },
            supportingText = message?.let { { Text(it) } },
            isError = isError,
            readOnly = readOnly,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = capitalization),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Opens the settings of the character, who is still called [name] until this form is saved. */
@Composable
private fun SettingsRow(name: String, enabled: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.character_settings_title, name)) },
        supportingContent = { Text(stringResource(R.string.character_settings_pictures)) },
        leadingContent = { Icon(Icons.Outlined.Settings, contentDescription = null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    )
}

/**
 * Opens the character's Lorebooks screen. Its links save at once there, apart from this form's
 * Save, so the row says so; what is typed here stays in the form meanwhile.
 */
@Composable
private fun LorebooksRow(enabled: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.character_lorebooks_row)) },
        supportingContent = { Text(stringResource(R.string.character_lorebooks_row_hint)) },
        leadingContent = { Icon(painterResource(R.drawable.ic_book_outline), contentDescription = null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    )
}

/** Opens the list of voices, whose own Save keeps the choice. Not there while characters have no voices. */
@Composable
private fun VoiceRow(row: CharacterVoiceRow, enabled: Boolean, onClick: () -> Unit) {
    val voice = when (row) {
        CharacterVoiceRow.Hidden -> return
        CharacterVoiceRow.SameAsEveryone -> stringResource(R.string.voice_same_as_everyone)
        is CharacterVoiceRow.Own -> row.voice?.let { voiceLabel(it) }
    }
    ListItem(
        headlineContent = { Text(stringResource(R.string.voice_title)) },
        supportingContent = voice?.let { { Text(it) } },
        leadingContent = { Icon(painterResource(R.drawable.ic_mic), contentDescription = null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    )
}

private const val DESCRIPTION_LINES = 6
private const val FIRST_MESSAGE_LINES = 4
private const val SCENARIO_LINES = 2

@Preview(name = "Edit · light", showBackground = true, heightDp = 1200)
@Preview(name = "Edit · dark", showBackground = true, heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterFormPreview() {
    val card = CharacterCard(name = "Juniper Hale", description = "{{char}} runs the only bakery in town that opens at midnight.", tags = "cozy")
    TravelingTavernTheme {
        Surface {
            CharacterForm(
                uiState = CreateCharacterUiState(form = card, editingId = "Juniper Hale.png", original = card),
                onFormChange = {},
                onChangePicture = {},
                onOpenLorebooks = {},
                onOpenList = {},
                onInfo = {},
                voiceRow = CharacterVoiceRow.Own(Voice("c", 3, "English (US)")),
                onOpenSettings = {}
            )
        }
    }
}
