package com.tiffles.travelingtavern.ui.chat.display.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.ui.chat.display.ExpressionCount
import com.tiffles.travelingtavern.ui.chat.display.LookSample
import com.tiffles.travelingtavern.ui.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The taps on [VisualNovelSection]. */
data class VisualNovelSectionActions(
    val onTurn: (Boolean) -> Unit = {},
    val onMessages: (MessageLook) -> Unit = {},
    val onRoom: (TextRoom) -> Unit = {},
    val onOpenExpressions: () -> Unit = {}
)

/** Visual novel mode: its switch, the character's pictures, and how messages look in it. [settings]: null until they are read. */
@Composable
fun VisualNovelSection(
    settings: VisualNovelSettings?,
    characterName: String,
    pictures: ExpressionCount,
    actions: VisualNovelSectionActions,
    sample: LookSample = LookSample()
) {
    SwitchRow(
        label = stringResource(R.string.visual_novel_title),
        supporting = stringResource(R.string.visual_novel_line),
        checked = settings?.isOn == true,
        enabled = settings != null,
        onCheckedChange = actions.onTurn,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
    if (characterName.isNotEmpty()) ExpressionsRow(characterName, pictures, actions.onOpenExpressions)
    SettingsGroupHeader(stringResource(R.string.chat_display_messages))
    LookChoices(settings?.messages, sample, actions.onMessages)
    SettingsGroupHeader(stringResource(R.string.chat_display_room))
    RoomChips(settings?.room, actions.onRoom)
}

@Composable
private fun ExpressionsRow(name: String, pictures: ExpressionCount, onClick: () -> Unit) {
    val line = when (pictures) {
        ExpressionCount.Loading -> null
        ExpressionCount.Failed -> stringResource(R.string.visual_novel_expressions_failed)
        is ExpressionCount.Added -> if (pictures.count == 0) {
            stringResource(R.string.visual_novel_expressions_none, name)
        } else {
            stringResource(R.string.visual_novel_expressions_count, pictures.count, Emotion.entries.size)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.visual_novel_expressions, name), style = MaterialTheme.typography.bodyLarge)
            line?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun TextRoom.labelRes(): Int = when (this) {
    TextRoom.HalfScreen -> R.string.chat_display_half
    TextRoom.FullScreen -> R.string.chat_display_full
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VisualNovelSectionPreview() = TravelingTavernTheme {
    Surface {
        Column { VisualNovelSection(VisualNovelSettings(isOn = true), "Ivy", ExpressionCount.Added(0), VisualNovelSectionActions()) }
    }
}
