package com.tiffles.travelingtavern.ui.chat.display.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.ui.chat.display.LookSample
import com.tiffles.travelingtavern.ui.components.SettingsCard
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Chat display → Look: how messages look in visual novel mode, and how much room they get. [settings]: null until they are read. */
@Composable
fun LookPage(
    settings: VisualNovelSettings?,
    sample: LookSample,
    onBack: () -> Unit,
    onMessages: (MessageLook) -> Unit,
    onRoom: (TextRoom) -> Unit,
    modifier: Modifier = Modifier
) {
    VoicePage(title = stringResource(R.string.visual_novel_look), onBack = onBack, modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsCard(stringResource(R.string.chat_display_messages)) {
                LookChoices(settings?.messages, sample, onMessages)
            }
            SettingsCard(stringResource(R.string.chat_display_room)) {
                RoomChips(settings?.room, onRoom)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomChips(selected: TextRoom?, onPick: (TextRoom) -> Unit) {
    FlowRow(
        modifier = Modifier.padding(horizontal = 16.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextRoom.entries.forEach { room ->
            FilterChip(
                selected = room == selected,
                onClick = { onPick(room) },
                label = { Text(stringResource(room.labelRes())) },
                modifier = Modifier.semantics { role = Role.RadioButton }
            )
        }
    }
}

@StringRes
internal fun MessageLook.labelRes(): Int = when (this) {
    MessageLook.Boxes -> R.string.chat_display_boxes
    MessageLook.Immersion -> R.string.chat_display_immersion
}

@StringRes
internal fun TextRoom.labelRes(): Int = when (this) {
    TextRoom.HalfScreen -> R.string.chat_display_half
    TextRoom.FullScreen -> R.string.chat_display_full
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LookPagePreview() = TravelingTavernTheme {
    LookPage(VisualNovelSettings(isOn = true), LookSample(), onBack = {}, onMessages = {}, onRoom = {})
}
