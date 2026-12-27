package com.tiffles.travelingtavern.ui.chat.scene.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.SceneAction
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.ui.chat.prompts.components.EditPromptsRow
import com.tiffles.travelingtavern.ui.chat.scene.CharacterVoice
import com.tiffles.travelingtavern.ui.chat.scene.SceneProblem
import com.tiffles.travelingtavern.ui.chat.scene.SceneUiState
import com.tiffles.travelingtavern.ui.chat.scene.VoiceSheetUse
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.settings.voice.components.voiceLabel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** What the Scene chip opens. A tap on anything but Mind read closes it first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SceneSheet(
    state: SceneUiState,
    onMindReadChange: (Boolean) -> Unit,
    onAction: (SceneAction) -> Unit,
    onPicture: () -> Unit,
    onEditPrompts: () -> Unit,
    onSetUpVoices: () -> Unit,
    onOpenVoiceSheet: (VoiceSheetUse) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        SceneSheetContent(
            state = state,
            onMindReadChange = onMindReadChange,
            onAction = { action ->
                onDismiss()
                onAction(action)
            },
            onPicture = {
                onDismiss()
                onPicture()
            },
            onEditPrompts = {
                onDismiss()
                onEditPrompts()
            },
            onSetUpVoices = {
                onDismiss()
                onSetUpVoices()
            },
            onOpenVoiceSheet = { use ->
                onDismiss()
                onOpenVoiceSheet(use)
            }
        )
    }
}

/**
 * The sheet's content: title, what went wrong, Mind read's switch, the three actions, Picture and Edit prompts. Those
 * don't need Mind read's state, so they work while it is loading or saving, or couldn't be loaded. Without
 * character voices, Voice note goes to where they are set up, and without a voice chosen for this character it opens
 * their voice sheet; neither asks for anything.
 */
@Composable
fun SceneSheetContent(
    state: SceneUiState,
    onMindReadChange: (Boolean) -> Unit,
    onAction: (SceneAction) -> Unit,
    onEditPrompts: () -> Unit,
    onSetUpVoices: () -> Unit = {},
    onPicture: () -> Unit = {},
    onOpenVoiceSheet: (VoiceSheetUse) -> Unit = {}
) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Text(
            text = stringResource(R.string.scene_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        state.problem?.let { SceneProblemLine(it) }
        SwitchRow(
            label = stringResource(R.string.scene_mind_read),
            supporting = stringResource(R.string.scene_mind_read_detail, state.characterName),
            checked = state.mindRead == true,
            enabled = state.canSwitch,
            onCheckedChange = onMindReadChange,
            modifier = Modifier.padding(top = 8.dp)
        )
        SceneActionRow(
            label = stringResource(R.string.scene_stir),
            detail = stringResource(R.string.scene_stir_detail),
            onClick = { onAction(SceneAction.StirThingsUp) }
        )
        SceneActionRow(
            label = stringResource(R.string.scene_side),
            detail = stringResource(R.string.scene_side_detail, state.characterName),
            onClick = { onAction(SceneAction.TheirSide) }
        )
        VoiceNoteRow(state, onAsk = { onAction(SceneAction.VoiceNote) }, onSetUpVoices, onOpenVoiceSheet)
        if (state.canHavePictures) {
            SceneActionRow(label = stringResource(R.string.make_picture_title), detail = stringResource(R.string.scene_picture_detail), onClick = onPicture)
        }
        EditPromptsRow(onEditPrompts)
    }
}

@Composable
private fun VoiceNoteRow(state: SceneUiState, onAsk: () -> Unit, onSetUpVoices: () -> Unit, onOpenVoiceSheet: (VoiceSheetUse) -> Unit) {
    val label = stringResource(R.string.scene_voice)
    val detail = stringResource(R.string.scene_voice_detail, state.characterName)
    when (val voice = state.voice) {
        null -> Row(
            modifier = Modifier.padding(top = 8.dp).fillMaxWidth().clickable(role = Role.Button, onClick = onSetUpVoices).heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LabelAndDetail(label, stringResource(R.string.scene_voice_set_up), Modifier.weight(1f))
            Text(stringResource(R.string.voice_set_up), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        CharacterVoice.NotChosen -> SceneActionRow(label, detail, onClick = { onOpenVoiceSheet(VoiceSheetUse.GetVoiceNote) })
        else -> Row(
            modifier = Modifier.padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier.weight(1f).clickable(role = Role.Button, onClick = onAsk).heightIn(min = 56.dp),
                contentAlignment = Alignment.CenterStart
            ) { LabelAndDetail(label, detail) }
            VoiceChip(voice, state.characterName, onClick = { onOpenVoiceSheet(VoiceSheetUse.Change) })
        }
    }
}

/** The voice the character has now; opens the sheet to change it. */
@Composable
private fun VoiceChip(voice: CharacterVoice, characterName: String, onClick: () -> Unit) {
    val name = when (voice) {
        is CharacterVoice.Own -> voice.voice?.let { voiceLabel(it) }
        else -> stringResource(R.string.scene_voice_default)
    }
    val description = if (name == null) stringResource(R.string.scene_voice_change_unknown, characterName) else stringResource(R.string.scene_voice_change, characterName, name)
    AssistChip(
        onClick = onClick,
        label = { Text(name ?: stringResource(R.string.voice_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.widthIn(max = 160.dp).semantics { contentDescription = description },
        trailingIcon = { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp)) },
        shape = CircleShape,
        colors = AssistChipDefaults.assistChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            labelColor = MaterialTheme.colorScheme.onSurface,
            trailingIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        border = null
    )
}

/** One of the things to ask for; laid out like the switch row above it. */
@Composable
private fun SceneActionRow(label: String, detail: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp),
        contentAlignment = Alignment.CenterStart
    ) { LabelAndDetail(label, detail) }
}

@Composable
private fun LabelAndDetail(label: String, detail: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A red line with its icon; TalkBack reads it when it appears. */
@Composable
private fun SceneProblemLine(problem: SceneProblem) {
    val text = when (problem) {
        SceneProblem.LoadFailed -> R.string.scene_load_failed
        SceneProblem.NotSaved -> R.string.scene_not_saved
        SceneProblem.Busy -> R.string.scene_busy
        SceneProblem.ChatLoading -> R.string.chat_loading_try_again
    }
    Row(
        modifier = Modifier.padding(top = 8.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_error),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp)
        )
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
}

@Preview(name = "Scene · light", showBackground = true)
@Preview(name = "Scene · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SceneSheetPreview() {
    TravelingTavernTheme {
        Surface { SceneSheetContent(SceneUiState(isOpen = true, characterName = "Theo", mindRead = true, voice = CharacterVoice.Own(Voice("b", 2, "", "Brian"))), onMindReadChange = {}, onAction = {}, onEditPrompts = {}) }
    }
}

@Preview(name = "Scene · not saved", showBackground = true)
@Composable
private fun SceneSheetNotSavedPreview() {
    TravelingTavernTheme {
        Surface {
            SceneSheetContent(
                SceneUiState(isOpen = true, characterName = "Theo", mindRead = false, problem = SceneProblem.NotSaved),
                onMindReadChange = {},
                onAction = {},
                onEditPrompts = {}
            )
        }
    }
}
