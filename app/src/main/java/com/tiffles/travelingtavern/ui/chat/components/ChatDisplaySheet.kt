package com.tiffles.travelingtavern.ui.chat.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.ui.chat.ChatDisplayUiState
import com.tiffles.travelingtavern.ui.chat.DisplaySwitch
import com.tiffles.travelingtavern.ui.components.SheetErrorLine
import com.tiffles.travelingtavern.ui.components.SheetMessage
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.settings.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Chat → ⋮ → Chat display: switches saved in SillyTavern, so they change the desktop's chat too. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDisplaySheet(state: ChatDisplayUiState, onSet: (DisplaySwitch, Boolean) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        ChatDisplayContent(state = state, onSet = onSet)
    }
}

/** The sheet's content: title, the line that it's saved in SillyTavern, and the Memory Books switches. */
@Composable
fun ChatDisplayContent(state: ChatDisplayUiState, onSet: (DisplaySwitch, Boolean) -> Unit) {
    Column(modifier = Modifier.padding(bottom = 16.dp)) {
        Text(
            text = stringResource(R.string.chat_display_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() }
        )
        Text(
            text = stringResource(R.string.chat_display_saved_in_sillytavern),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp)
        )
        val display = state.display
        when {
            state.loadFailed -> SheetMessage(stringResource(R.string.chat_display_load_failed), Modifier.padding(16.dp))
            display == null -> Unit
            else -> MemoryBooksSwitches(state, display, onSet)
        }
    }
}

@Composable
private fun MemoryBooksSwitches(state: ChatDisplayUiState, display: MemoryBooksDisplay, onSet: (DisplaySwitch, Boolean) -> Unit) {
    SettingsGroupHeader(stringResource(R.string.chat_display_memory_books))
    if (state.saveFailed) SheetErrorLine(stringResource(R.string.chat_display_save_failed))
    val waitLine = stringResource(R.string.chat_display_after_reply)
    val rowModifier = Modifier.padding(horizontal = 16.dp)
    SwitchRow(
        label = stringResource(R.string.chat_display_line),
        supporting = if (state.waiting == DisplaySwitch.Line) waitLine else stringResource(R.string.chat_display_line_detail),
        checked = display.line,
        enabled = !state.saving,
        onCheckedChange = { onSet(DisplaySwitch.Line, it) },
        modifier = rowModifier
    )
    SwitchRow(
        label = stringResource(R.string.chat_display_jump),
        supporting = if (state.waiting == DisplaySwitch.JumpButton) waitLine else stringResource(R.string.chat_display_jump_detail),
        checked = display.jumpButton,
        enabled = !state.saving,
        onCheckedChange = { onSet(DisplaySwitch.JumpButton, it) },
        modifier = rowModifier
    )
    SwitchRow(
        label = stringResource(R.string.chat_display_clip),
        supporting = stringResource(if (state.clipTurnedOn) R.string.chat_display_clip_after_reload else R.string.chat_display_clip_detail),
        checked = display.clipButton,
        enabled = !state.saving,
        onCheckedChange = { onSet(DisplaySwitch.ClipButton, it) },
        modifier = rowModifier
    )
}

@Preview(name = "Chat display · light", showBackground = true)
@Preview(name = "Chat display · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatDisplayPreview() {
    TravelingTavernTheme {
        Surface {
            ChatDisplayContent(
                state = ChatDisplayUiState(open = true, display = MemoryBooksDisplay(line = true, jumpButton = false, clipButton = true), waiting = DisplaySwitch.Line),
                onSet = { _, _ -> }
            )
        }
    }
}
