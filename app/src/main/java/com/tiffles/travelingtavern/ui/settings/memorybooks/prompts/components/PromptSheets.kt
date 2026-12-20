package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.Choice
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.ChoiceSheet
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.PromptConfirm

/** Use in a profile: the profiles the app may change, those already using [prompt] marked. */
@Composable
fun UsePromptSheet(prompt: MemoryPrompt, profiles: List<MemoryBooksProfile>, onPick: (MemoryBooksProfile) -> Unit, onDismiss: () -> Unit) {
    ChoiceSheet(
        title = stringResource(R.string.mb_prompts_use_title),
        choices = profiles.map { Choice(it, if (it.prompt == prompt.key) stringResource(R.string.mb_prompts_use_current, it.name) else it.name) },
        selected = profiles.firstOrNull { it.prompt == prompt.key },
        onPick = onPick,
        onDismiss = onDismiss,
        header = {
            Hint(stringResource(if (profiles.isEmpty()) R.string.mb_prompts_use_none else R.string.mb_prompts_use_detail))
        }
    )
}

/** New prompt: the prompts it can start as a copy of. */
@Composable
fun StartFromSheet(prompts: List<MemoryPrompt>, onPick: (MemoryPrompt) -> Unit, onDismiss: () -> Unit) {
    ChoiceSheet(
        title = stringResource(R.string.mb_prompts_start_from),
        choices = prompts.map { Choice(it, it.name) },
        selected = null,
        onPick = onPick,
        onDismiss = onDismiss,
        header = { Hint(stringResource(R.string.mb_prompts_start_from_detail)) }
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

/**
 * Delete (the red delete dialog, naming the profiles that will fall back to Memory Books' basic
 * default prompt) or Reset to original (a plain confirm: Memory Books' own text comes back).
 */
@Composable
fun PromptConfirmDialog(confirm: PromptConfirm, working: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    when (confirm) {
        is PromptConfirm.Delete -> ConfirmDeleteDialog(
            title = stringResource(R.string.mb_prompts_delete_title),
            warning = stringResource(R.string.mb_prompts_delete_warning, confirm.prompt.name),
            message = deleteLine(confirm.prompt.usedBy),
            confirmLabel = stringResource(R.string.mb_prompts_delete_confirm),
            onConfirm = onConfirm,
            onDismiss = onDismiss,
            isWorking = working
        )
        is PromptConfirm.Reset -> ConfirmDialog(
            title = stringResource(R.string.mb_prompts_reset_title, confirm.prompt.name),
            message = stringResource(R.string.mb_prompts_reset_message),
            confirmLabel = stringResource(R.string.mb_prompts_reset_confirm),
            onConfirm = onConfirm,
            onDismiss = onDismiss
        )
    }
}

@Composable
private fun deleteLine(usedBy: List<String>): String = when (usedBy.size) {
    0 -> stringResource(R.string.mb_prompts_delete_unused)
    1 -> stringResource(R.string.mb_prompts_delete_used_one, usedBy.single())
    else -> stringResource(R.string.mb_prompts_delete_used_many, usedBy.joinToString(", "))
}
