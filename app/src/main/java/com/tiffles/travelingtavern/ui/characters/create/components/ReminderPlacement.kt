package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.ReminderFrom
import com.tiffles.travelingtavern.ui.components.FieldLabel
import com.tiffles.travelingtavern.ui.components.SpokenLabel
import com.tiffles.travelingtavern.ui.components.outlinedButtonColors
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** "Goes above the last [4] messages": the box takes whole numbers up to SillyTavern's limit; empty shows the default. */
@Composable
fun ReminderDepthRow(depth: String, onDepthChange: (String) -> Unit, readOnly: Boolean, onInfo: (CharacterInfo) -> Unit) {
    val label = stringResource(R.string.character_depth)
    val depthWidth = with(LocalDensity.current) { FOUR_DIGITS.toDp() } + BOX_PADDING
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LabelWithInfo(label, CharacterInfo.ReminderDepth, onInfo, modifier = Modifier.weight(1f))
        OutlinedTextField(
            value = depth,
            onValueChange = { typed -> reminderDepthOf(typed)?.let(onDepthChange) },
            placeholder = {
                Text(
                    CharacterCard.DEFAULT_REMINDER_DEPTH.toString(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            prefix = { SpokenLabel(label) },
            readOnly = readOnly,
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(depthWidth)
        )
        Text(stringResource(R.string.character_depth_unit), style = MaterialTheme.typography.bodyLarge)
    }
}

/** The digits in [typed]; null when they make a number over the limit, so the box keeps what it had. */
internal fun reminderDepthOf(typed: String): String? {
    val digits = typed.filter { it in '0'..'9' }
    val fits = digits.isEmpty() || (digits.toIntOrNull() ?: Int.MAX_VALUE) <= CharacterCard.MAX_REMINDER_DEPTH
    return digits.takeIf { fits }
}

/** Who the reminder comes from: a button with the choice, its menu under it. */
@Composable
fun ReminderFromRow(from: ReminderFrom, onFromChange: (ReminderFrom) -> Unit, enabled: Boolean, onInfo: (CharacterInfo) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.character_from)
    val choice = stringResource(from.label())
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LabelWithInfo(label, CharacterInfo.ReminderFrom, onInfo, modifier = Modifier.weight(1f))
        Box {
            OutlinedButton(
                colors = outlinedButtonColors(),
                onClick = { open = true },
                enabled = enabled,
                shape = MaterialTheme.shapes.small,
                contentPadding = PaddingValues(start = 16.dp, end = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "$label: $choice" }
            ) {
                Text(choice, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            DropdownMenu(expanded = open && enabled, onDismissRequest = { open = false }) {
                ReminderFrom.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(stringResource(option.label())) },
                        onClick = {
                            open = false
                            onFromChange(option)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LabelWithInfo(label: String, info: CharacterInfo, onInfo: (CharacterInfo) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FieldLabel(label, modifier = Modifier.weight(1f, fill = false))
        CharacterInfoIcon(info, onInfo)
    }
}

private fun ReminderFrom.label(): Int = when (this) {
    ReminderFrom.Note -> R.string.character_from_note
    ReminderFrom.You -> R.string.character_from_you
    ReminderFrom.Character -> R.string.character_from_character
}

/** Room for four digits, which grows with the system's text size, and the box's own padding. */
private val FOUR_DIGITS = 48.sp
private val BOX_PADDING = 32.dp

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ReminderPlacementPreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ReminderDepthRow(depth = "4", onDepthChange = {}, readOnly = false, onInfo = {})
                ReminderFromRow(from = ReminderFrom.Note, onFromChange = {}, enabled = true, onInfo = {})
            }
        }
    }
}
