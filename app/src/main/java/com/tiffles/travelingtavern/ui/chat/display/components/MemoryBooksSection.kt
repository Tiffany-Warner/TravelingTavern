package com.tiffles.travelingtavern.ui.chat.display.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.DisplaySwitch
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.ui.chat.display.MemoryBooksDisplayState
import com.tiffles.travelingtavern.ui.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.components.SheetErrorLine
import com.tiffles.travelingtavern.ui.components.SheetMessage
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Memory Books' switches, with the line that they are saved in SillyTavern, so they change the desktop's chat too. */
@Composable
fun MemoryBooksSection(state: MemoryBooksDisplayState, onSet: (DisplaySwitch, Boolean) -> Unit) {
    SettingsGroupHeader(stringResource(R.string.chat_display_memory_books))
    Text(
        text = stringResource(R.string.chat_display_saved_in_sillytavern),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
    )
    val display = state.display
    when {
        state.loadFailed -> SheetMessage(stringResource(R.string.chat_display_load_failed), Modifier.padding(16.dp))
        display == null -> Unit
        else -> MemoryBooksSwitches(state, display, onSet)
    }
}

@Composable
private fun MemoryBooksSwitches(state: MemoryBooksDisplayState, display: MemoryBooksDisplay, onSet: (DisplaySwitch, Boolean) -> Unit) {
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

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryBooksSectionPreview() = TravelingTavernTheme {
    Surface {
        Column {
            MemoryBooksSection(
                state = MemoryBooksDisplayState(display = MemoryBooksDisplay(line = true, jumpButton = false, clipButton = true), saveFailed = true),
                onSet = { _, _ -> }
            )
        }
    }
}
