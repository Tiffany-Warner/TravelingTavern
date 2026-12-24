package com.tiffles.travelingtavern.ui.settings.memorybooks.components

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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * A row showing a setting's [value] under its [title], with a chevron; the whole row (at least
 * 64 dp tall) opens its choices. Off ([enabled] false): no chevron, and the secondary color.
 */
@Composable
fun ValueRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = color)
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (enabled) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/** One choice in a [ChoiceSheet]: its [value] and what it shows. */
data class Choice<T>(val value: T, val label: String)

/** A bottom sheet with one list of [choices]; a tap picks one. [header] goes above the list (a hint or a switch between kinds). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ChoiceSheet(
    title: String,
    choices: List<Choice<T>>,
    selected: T?,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    header: @Composable () -> Unit = {}
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        ChoiceList(title = title, choices = choices, selected = selected, onPick = onPick, header = header)
    }
}

/** The sheet's content: a heading, the [header] and one radio row per choice. */
@Composable
fun <T> ChoiceList(
    title: String,
    choices: List<Choice<T>>,
    selected: T?,
    onPick: (T) -> Unit,
    header: @Composable () -> Unit = {}
) {
    Column(modifier = Modifier.padding(bottom = 16.dp).verticalScroll(rememberScrollState())) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() }
        )
        header()
        Column(modifier = Modifier.padding(top = 8.dp).selectableGroup()) {
            choices.forEach { choice -> ChoiceRow(choice.label, choice.value == selected) { onPick(choice.value) } }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Preview(name = "Rows · light", showBackground = true)
@Preview(name = "Rows · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryBooksRowsPreview() {
    TravelingTavernTheme {
        Surface {
            Column {
                ValueRow(title = "How often", value = "Every 50 messages", onClick = {})
                ValueRow(title = "Keep newest visible", value = "Set in full SillyTavern", onClick = {}, enabled = false)
                ChoiceList(
                    title = "Keep newest visible",
                    choices = listOf(Choice(0, "None"), Choice(2, "2 messages"), Choice(5, "5 messages")),
                    selected = 2,
                    onPick = {}
                )
            }
        }
    }
}
