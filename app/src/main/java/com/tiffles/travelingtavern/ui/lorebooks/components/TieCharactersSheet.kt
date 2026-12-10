package com.tiffles.travelingtavern.ui.lorebooks.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.ui.components.CharacterAvatar
import com.tiffles.travelingtavern.ui.lorebooks.TieOption
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The Tie sheet: every character with a checkbox, searchable. Checking or unchecking calls
 * [onTieChange] (the screen confirms an untie first). [failed] shows the "didn't work" line;
 * [enabled] false greys out every row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TieCharactersSheet(
    options: List<TieOption>,
    onTieChange: (characterId: String, tied: Boolean) -> Unit,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
    failed: Boolean = false
) {
    var query by rememberSaveable { mutableStateOf("") }
    // Expanded only, as Create lorebook's sheet: a half-open sheet would put the search field under the keyboard.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    ) {
        TieCharactersContent(
            options = options,
            query = query,
            onQueryChange = { query = it },
            onTieChange = onTieChange,
            enabled = enabled,
            failed = failed
        )
    }
}

/**
 * The sheet's content. Rows keep the order they had when it opened (tied ones first), so a row
 * doesn't jump away from the finger when it's checked; characters that appear later go last.
 */
@Composable
fun TieCharactersContent(
    options: List<TieOption>,
    query: String,
    onQueryChange: (String) -> Unit,
    onTieChange: (characterId: String, tied: Boolean) -> Unit,
    enabled: Boolean = true,
    failed: Boolean = false
) {
    // Taken from the first non-empty list, in case the sheet opened before the library arrived.
    var openingOrder by rememberSaveable { mutableStateOf<List<String>?>(null) }
    if (openingOrder == null && options.isNotEmpty()) openingOrder = options.map { it.character.id }
    val shown = remember(options, openingOrder, query) {
        val rank = openingOrder.orEmpty().withIndex().associate { it.value to it.index }
        options.sortedBy { rank[it.character.id] ?: Int.MAX_VALUE }
            .filter { query.isBlank() || it.character.name.contains(query.trim(), ignoreCase = true) }
    }
    Column(modifier = Modifier.padding(bottom = 16.dp).imePadding()) {
        Text(
            text = stringResource(R.string.lorebook_tie_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() }
        )
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.lorebook_tie_search)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        if (failed) {
            Text(
                text = stringResource(R.string.lorebook_tie_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        when {
            options.isEmpty() -> SheetMessage(stringResource(R.string.lorebook_tie_no_characters))
            shown.isEmpty() -> SheetMessage(stringResource(R.string.lorebook_tie_no_match))
            else -> LazyColumn {
                items(shown, key = { it.character.id }) { option ->
                    TieRow(option = option, enabled = enabled, onTieChange = onTieChange)
                }
            }
        }
    }
}

@Composable
private fun SheetMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(16.dp)
    )
}

/** Picture, name ("Primary" under it when locked) and a checkbox; the whole row is the target. */
@Composable
private fun TieRow(option: TieOption, enabled: Boolean, onTieChange: (String, Boolean) -> Unit) {
    val rowEnabled = enabled && !option.isPrimary && !option.isSaving
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(
                value = option.isTied,
                enabled = rowEnabled,
                role = Role.Checkbox,
                onValueChange = { onTieChange(option.character.id, it) }
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CharacterAvatar(imageUrl = option.character.avatarUrl, name = option.character.name, size = 40.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(option.character.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (option.isPrimary) {
                Text(
                    text = stringResource(R.string.lorebook_tie_primary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        // The row handles the tap; the checkbox only shows the state.
        Checkbox(checked = option.isTied, onCheckedChange = null, enabled = rowEnabled)
    }
}

private val previewOptions = listOf(
    TieOption(CharacterSummary("Mara.png", "Mara", "", "", null), isTied = true, isPrimary = true),
    TieOption(CharacterSummary("Elias.png", "Elias", "", "", null), isTied = true, isPrimary = false),
    TieOption(CharacterSummary("Rook.png", "Rook", "", "", null), isTied = false, isPrimary = false, isSaving = true),
    TieOption(CharacterSummary("Seraphina.png", "Seraphina", "", "", null), isTied = false, isPrimary = false)
)

@Preview(name = "Tie sheet · light", showBackground = true)
@Preview(name = "Tie sheet · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TieCharactersContentPreview() {
    TravelingTavernTheme {
        TieCharactersContent(options = previewOptions, query = "", onQueryChange = {}, onTieChange = { _, _ -> })
    }
}

@Preview(name = "Tie sheet · failed", showBackground = true)
@Composable
private fun TieCharactersContentFailedPreview() {
    TravelingTavernTheme {
        TieCharactersContent(options = previewOptions, query = "", onQueryChange = {}, onTieChange = { _, _ -> }, failed = true)
    }
}
