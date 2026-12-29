package com.tiffles.travelingtavern.ui.chat.scene.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.IconButton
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
import com.tiffles.travelingtavern.ui.chat.scene.CharacterVoice
import com.tiffles.travelingtavern.ui.chat.scene.SceneProblem
import com.tiffles.travelingtavern.ui.chat.scene.SceneUiState
import com.tiffles.travelingtavern.ui.chat.scene.VoiceSheetUse
import com.tiffles.travelingtavern.ui.components.TileGrid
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
 * The sheet's content: title with Edit prompts, what went wrong, and a tile each for Mind read and the three actions. The
 * actions don't need Mind read's state, so they work while it is loading or saving, or couldn't be loaded.
 */
@Composable
fun SceneSheetContent(
    state: SceneUiState,
    onMindReadChange: (Boolean) -> Unit,
    onAction: (SceneAction) -> Unit,
    onEditPrompts: () -> Unit,
    onSetUpVoices: () -> Unit = {},
    onOpenVoiceSheet: (VoiceSheetUse) -> Unit = {}
) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        SceneTitle(onEditPrompts)
        state.problem?.let { SceneProblemLine(it) }
        TileGrid(
            columns = 2,
            tiles = listOf(
                { MindReadTile(state, onMindReadChange, it) },
                {
                    SceneTile(
                        R.drawable.ic_bolt, stringResource(R.string.scene_stir), stringResource(R.string.scene_stir_detail),
                        onClick = { onAction(SceneAction.StirThingsUp) }, modifier = it
                    )
                },
                {
                    SceneTile(
                        R.drawable.ic_visibility, stringResource(R.string.scene_side), stringResource(R.string.scene_side_detail, state.characterName),
                        onClick = { onAction(SceneAction.TheirSide) }, modifier = it
                    )
                },
                { VoiceNoteTile(state, onAsk = { onAction(SceneAction.VoiceNote) }, onSetUpVoices, onOpenVoiceSheet, it) }
            ),
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun SceneTitle(onEditPrompts: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.scene_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        IconButton(onClick = onEditPrompts) {
            Icon(painterResource(R.drawable.ic_tune), contentDescription = stringResource(R.string.app_prompts_edit))
        }
    }
}

@Composable
private fun MindReadTile(state: SceneUiState, onChange: (Boolean) -> Unit, modifier: Modifier) = SceneSwitchTile(
    iconRes = R.drawable.ic_thought,
    label = stringResource(R.string.scene_mind_read),
    detail = stringResource(R.string.scene_mind_read_detail, state.characterName),
    isOn = state.mindRead == true,
    isKnown = state.mindRead != null,
    enabled = state.canSwitch,
    onChange = onChange,
    modifier = modifier
)

/**
 * Asks for a voice note. Without character voices it goes to where they are set up, and without a voice chosen for this
 * character it opens their voice sheet; neither asks for anything.
 */
@Composable
private fun VoiceNoteTile(
    state: SceneUiState,
    onAsk: () -> Unit,
    onSetUpVoices: () -> Unit,
    onOpenVoiceSheet: (VoiceSheetUse) -> Unit,
    modifier: Modifier
) {
    val voice = state.voice
    SceneTile(
        iconRes = R.drawable.ic_mic,
        label = stringResource(R.string.scene_voice),
        detail = if (voice == null) stringResource(R.string.scene_voice_set_up) else stringResource(R.string.scene_voice_detail, state.characterName),
        onClick = when (voice) {
            null -> onSetUpVoices
            CharacterVoice.NotChosen -> ({ onOpenVoiceSheet(VoiceSheetUse.GetVoiceNote) })
            else -> onAsk
        },
        modifier = modifier
    ) {
        when (voice) {
            null -> Text(stringResource(R.string.voice_set_up), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            CharacterVoice.NotChosen -> Unit
            else -> VoiceChip(voice, state.characterName, onClick = { onOpenVoiceSheet(VoiceSheetUse.Change) })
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
            labelColor = MaterialTheme.colorScheme.onSurface,
            trailingIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = MaterialTheme.colorScheme.outline)
    )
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
