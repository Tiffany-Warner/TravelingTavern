package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPromptRules
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.PromptAction
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * One prompt: its name, the first line of its text and the profiles using it. A built-in Memory
 * Books keeps in its own code has no text the app can read: its row says so and doesn't open. A tap
 * opens the editor; ⋮ opens [actions] in a dropdown under it.
 */
@Composable
fun PromptRow(
    prompt: MemoryPrompt,
    actions: List<PromptAction>,
    enabled: Boolean,
    onOpen: () -> Unit,
    onAction: (PromptAction) -> Unit
) {
    Surface(
        onClick = onOpen,
        enabled = enabled && prompt.inFile,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(prompt.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val line = prompt.text?.let { MemoryPromptRules.firstLine(it) } ?: stringResource(R.string.mb_prompts_builtin_unchanged)
                Text(line, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                usedByLine(prompt.usedBy)?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (actions.isNotEmpty()) PromptMenu(prompt.name, actions, enabled, onAction)
        }
    }
}

/** "Used by Main", "Used by 2 profiles", or null when no profile uses it. */
@Composable
fun usedByLine(usedBy: List<String>): String? = when (usedBy.size) {
    0 -> null
    1 -> stringResource(R.string.mb_prompts_used_by_one, usedBy.single())
    else -> pluralStringResource(R.plurals.mb_prompts_used_by_many, usedBy.size, usedBy.size)
}

/** A prompt's ⋮ and its dropdown; Delete and Reset to original in red. */
@Composable
fun PromptMenu(name: String?, actions: List<PromptAction>, enabled: Boolean, onAction: (PromptAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled) {
            val description = name?.let { stringResource(R.string.mb_prompts_more, it) } ?: stringResource(R.string.mb_prompt_more)
            Icon(Icons.Filled.MoreVert, contentDescription = description)
        }
        DropdownMenu(expanded = open && enabled, onDismissRequest = { open = false }) {
            actions.forEach { action ->
                val red = action == PromptAction.Delete || action == PromptAction.Reset
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(label(action)),
                            color = if (red) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    onClick = {
                        open = false
                        onAction(action)
                    }
                )
            }
        }
    }
}

@StringRes
private fun label(action: PromptAction): Int = when (action) {
    PromptAction.Duplicate -> R.string.mb_prompts_duplicate
    PromptAction.UseInProfile -> R.string.mb_prompts_use_in_profile
    PromptAction.Delete -> R.string.mb_prompts_delete
    PromptAction.Reset -> R.string.mb_prompts_reset
}

@Preview(name = "Prompt rows · light", showBackground = true)
@Preview(name = "Prompt rows · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PromptRowPreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PromptRow(
                    MemoryPrompt("mine", "Archivist", "You are a careful archivist.\nReturn JSON.", usedBy = listOf("Main")),
                    listOf(PromptAction.Duplicate, PromptAction.UseInProfile, PromptAction.Delete),
                    enabled = true, onOpen = {}, onAction = {}
                )
                PromptRow(MemoryPrompt("minimal", "Minimal", builtin = true), listOf(PromptAction.UseInProfile), enabled = true, onOpen = {}, onAction = {})
            }
        }
    }
}
