package com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptRuns
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * One side prompt: its name and when Memory Books runs it. One that runs by itself also says that it
 * then calls the model on its own, and has an on/off switch ([enabled] shows its state, [canSwitch]
 * whether it can change now). Memory Assistance only says it is set up in full SillyTavern and
 * doesn't open. A tap on any other row opens the editor.
 */
@Composable
fun SidePromptRow(
    prompt: SidePrompt,
    enabled: Boolean,
    canSwitch: Boolean,
    canOpen: Boolean,
    onOpen: () -> Unit,
    onSwitch: (Boolean) -> Unit
) {
    Surface(
        onClick = onOpen,
        enabled = canOpen && !prompt.assistance,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(prompt.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(runsLine(prompt), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (prompt.canSwitch) {
                    Text(
                        stringResource(R.string.mb_model_on_its_own),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (prompt.canSwitch) {
                val description = stringResource(R.string.mb_side_switch, prompt.name)
                Switch(
                    checked = enabled,
                    onCheckedChange = onSwitch,
                    enabled = canSwitch,
                    modifier = Modifier.padding(start = 12.dp).semantics { contentDescription = description }
                )
            }
        }
    }
}

/** When Memory Books runs it: "After each memory · Every 25 messages", "Only when you run it.", … */
@Composable
fun runsLine(prompt: SidePrompt): String {
    if (prompt.assistance) return stringResource(R.string.mb_side_assistance)
    val runs = prompt.runs
    val parts = buildList {
        if (runs.afterMemory) add(stringResource(R.string.mb_side_runs_after_memory))
        runs.everyMessages?.let { add(pluralStringResource(R.plurals.mb_side_runs_every, it, it)) }
    }
    return when {
        parts.isNotEmpty() -> parts.joinToString(stringResource(R.string.mb_side_runs_separator))
        runs.byHand -> stringResource(R.string.mb_side_runs_by_hand)
        else -> stringResource(R.string.mb_side_runs_never)
    }
}

@Preview(name = "Side prompt rows · light", showBackground = true)
@Preview(name = "Side prompt rows · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SidePromptRowPreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val assess = SidePrompt("assess", "Assess", enabled = true, prompt = "P", responseFormat = "F", runs = SidePromptRuns(afterMemory = true, byHand = true))
                SidePromptRow(assess, enabled = true, canSwitch = true, canOpen = true, onOpen = {}, onSwitch = {})
                val notes = SidePrompt("notes", "Notes", enabled = false, prompt = "P", responseFormat = "", runs = SidePromptRuns(byHand = true))
                SidePromptRow(notes, enabled = false, canSwitch = true, canOpen = true, onOpen = {}, onSwitch = {})
                val assistance = SidePrompt("clip-review", "Memory Assistance", enabled = false, prompt = "P", responseFormat = "", assistance = true)
                SidePromptRow(assistance, enabled = false, canSwitch = false, canOpen = true, onOpen = {}, onSwitch = {})
            }
        }
    }
}
