package com.tiffles.travelingtavern.ui.chat.display.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.NeutralTint
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.ui.chat.display.ExpressionCount
import com.tiffles.travelingtavern.ui.chat.visualnovel.toColor
import com.tiffles.travelingtavern.ui.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.theme.AmberContainerDark
import com.tiffles.travelingtavern.ui.theme.BackgroundDark
import com.tiffles.travelingtavern.ui.theme.OnAmberContainerDark
import com.tiffles.travelingtavern.ui.theme.OnImageScrim
import com.tiffles.travelingtavern.ui.theme.SurfaceContainerHighDark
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
fun VisualNovelSection(settings: VisualNovelSettings?, characterName: String, pictures: ExpressionCount, actions: VisualNovelSectionActions) {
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
    Row(
        modifier = Modifier.padding(horizontal = 16.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MessageLook.entries.forEach { look ->
            LookChoice(look, isSelected = look == settings?.messages, onPick = { actions.onMessages(look) }, modifier = Modifier.weight(1f))
        }
    }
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

/** A small chat in [look], and its name with a radio button under it: one tap target. */
@Composable
private fun LookChoice(look: MessageLook, isSelected: Boolean, onPick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onPick)
            .padding(4.dp)
    ) {
        val outline = if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, SampleShape) else Modifier
        SampleChat(look, outline)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
            RadioButton(selected = isSelected, onClick = null, modifier = Modifier.padding(horizontal = 8.dp))
            Text(
                stringResource(if (look == MessageLook.Boxes) R.string.chat_display_boxes else R.string.chat_display_immersion),
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

private val SampleShape = RoundedCornerShape(12.dp)

/** Two messages as bars on a dark picture, the character's and the user's. In the same colors in both themes, like the chat. */
@Composable
private fun SampleChat(look: MessageLook, modifier: Modifier = Modifier) {
    val isBoxes = look == MessageLook.Boxes
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(112.dp)
            .clip(SampleShape)
            .background(if (isBoxes) BackgroundDark else NeutralTint.toColor())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)
    ) {
        SampleMessage(listOf(0.95f, 0.7f), OnImageScrim, SurfaceContainerHighDark.takeIf { isBoxes }, Alignment.Start)
        SampleMessage(listOf(0.8f), OnAmberContainerDark, AmberContainerDark.takeIf { isBoxes }, Alignment.End)
    }
}

@Composable
private fun SampleMessage(lines: List<Float>, text: Color, card: Color?, side: Alignment.Horizontal) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (side == Alignment.End) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .background(card ?: Color.Transparent, RoundedCornerShape(8.dp))
                .padding(8.dp),
            horizontalAlignment = side,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            lines.forEach { Box(Modifier.fillMaxWidth(it).height(5.dp).background(text, RoundedCornerShape(3.dp))) }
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
