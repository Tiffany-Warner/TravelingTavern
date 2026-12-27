package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** One choice in a [ChoiceSheet]: its [value] and what it shows. */
data class Choice<T>(val value: T, val label: String)

/**
 * A bottom sheet with one list of [choices]; a tap picks one. [header] goes above the list (a hint or a
 * switch between kinds), [note] is a quiet line below it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ChoiceSheet(
    title: String,
    choices: List<Choice<T>>,
    selected: T?,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    note: String? = null,
    header: @Composable () -> Unit = {}
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        ChoiceList(title = title, choices = choices, selected = selected, onPick = onPick, note = note, header = header)
    }
}

/** The sheet's content: a heading, the [header], one radio row per choice and the [note]. */
@Composable
fun <T> ChoiceList(
    title: String,
    choices: List<Choice<T>>,
    selected: T?,
    onPick: (T) -> Unit,
    note: String? = null,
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
        note?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
            )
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

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChoiceListPreview() {
    TravelingTavernTheme {
        Surface {
            ChoiceList(
                title = "Keep newest visible",
                choices = listOf(Choice(0, "None"), Choice(2, "2 messages"), Choice(5, "5 messages")),
                selected = 2,
                onPick = {},
                note = "Older messages are hidden."
            )
        }
    }
}
