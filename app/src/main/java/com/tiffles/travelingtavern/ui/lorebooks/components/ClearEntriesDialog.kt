package com.tiffles.travelingtavern.ui.lorebooks.components

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Asks before every one of [entries] is deleted from [lorebookName]. When Memory Books made some of
 * them, it also says that they aren't made again: Memory Books notes in the chat, not in the
 * lorebook, how far its memories go.
 */
@Composable
fun ClearEntriesDialog(
    lorebookName: String,
    entries: List<LorebookEntry>,
    isWorking: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val memories = entries.count { it.isMemory }
    val memoryLine = if (memories > 0) pluralStringResource(R.plurals.lorebook_clear_memories, memories, memories) else null
    ConfirmDeleteDialog(
        title = stringResource(R.string.lorebook_clear_title),
        warning = pluralStringResource(R.plurals.lorebook_clear_warning, entries.size, entries.size, lorebookName),
        message = listOfNotNull(memoryLine, stringResource(R.string.lorebook_clear_message)).joinToString("\n\n"),
        confirmLabel = stringResource(R.string.lorebook_clear_action),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        isWorking = isWorking
    )
}

@Preview(name = "Clear entries · light", showBackground = true)
@Preview(name = "Clear entries · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ClearEntriesDialogPreview() {
    TravelingTavernTheme {
        ClearEntriesDialog(
            lorebookName = "Harbor City",
            entries = List(12) { LorebookEntry(it, "Entry $it", emptyList(), "", enabled = true, isMemory = it < 9) },
            isWorking = false,
            onConfirm = {},
            onDismiss = {}
        )
    }
}
