package com.tiffles.travelingtavern.ui.chat.scene.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.SceneAction
import com.tiffles.travelingtavern.ui.chat.scene.SceneProblem
import com.tiffles.travelingtavern.ui.chat.scene.SceneUiState
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** What the Scene chip opens. A tap on an action or on Edit prompts closes it first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SceneSheet(
    state: SceneUiState,
    onMindReadChange: (Boolean) -> Unit,
    onAction: (SceneAction) -> Unit,
    onEditPrompts: () -> Unit,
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
            }
        )
    }
}

/**
 * The sheet's content: title, what went wrong, Mind read's switch, the two actions and Edit prompts. Those
 * don't need Mind read's state, so they work while it is loading or saving, or couldn't be loaded.
 */
@Composable
fun SceneSheetContent(
    state: SceneUiState,
    onMindReadChange: (Boolean) -> Unit,
    onAction: (SceneAction) -> Unit,
    onEditPrompts: () -> Unit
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
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        EditPromptsRow(onEditPrompts)
    }
}

@Composable
private fun EditPromptsRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.scene_edit_prompts), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A tap writes one reply; laid out like the switch row above it. */
@Composable
private fun SceneActionRow(label: String, detail: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp),
        verticalArrangement = Arrangement.Center
    ) {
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
        Surface { SceneSheetContent(SceneUiState(isOpen = true, characterName = "Theo", mindRead = true), onMindReadChange = {}, onAction = {}, onEditPrompts = {}) }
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
