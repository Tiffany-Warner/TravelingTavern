package com.tiffles.travelingtavern.ui.characters.lorebooks.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.ui.characters.lorebooks.AddLorebookOption
import com.tiffles.travelingtavern.ui.components.LorebookRow
import com.tiffles.travelingtavern.ui.components.entryCountLabel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The Add lorebooks sheet. New checks are collected and tied together by Add N; unchecking an
 * already tied lorebook calls [onUntie] at once (the screen confirms first). The Primary is locked
 * here. [errorMessage] shows above the list when a change didn't work; [isAdding] greys everything
 * out while Add runs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddLorebooksSheet(
    options: List<AddLorebookOption>,
    onAdd: (Set<String>) -> Unit,
    onUntie: (name: String) -> Unit,
    onDismiss: () -> Unit,
    isAdding: Boolean = false,
    errorMessage: String? = null
) {
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // Expanded only, as the Tie sheet: a half-open sheet would put the search field under the keyboard.
    ModalBottomSheet(
        onDismissRequest = { if (!isAdding) onDismiss() },
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    ) {
        AddLorebooksContent(
            options = options,
            query = query,
            onQueryChange = { query = it },
            picked = picked.toSet(),
            onPickedChange = { picked = it.toList() },
            onAdd = onAdd,
            onUntie = onUntie,
            isAdding = isAdding,
            errorMessage = errorMessage
        )
    }
}

/**
 * The sheet's content. Rows keep the order they had when it opened (tied ones first), so a row
 * doesn't move away from the finger; lorebooks that appear later go last.
 */
@Composable
fun AddLorebooksContent(
    options: List<AddLorebookOption>,
    query: String,
    onQueryChange: (String) -> Unit,
    picked: Set<String>,
    onPickedChange: (Set<String>) -> Unit,
    onAdd: (Set<String>) -> Unit,
    onUntie: (name: String) -> Unit,
    isAdding: Boolean = false,
    errorMessage: String? = null
) {
    var openingOrder by rememberSaveable { mutableStateOf<List<String>?>(null) }
    if (openingOrder == null && options.isNotEmpty()) openingOrder = options.map { it.card.lorebook.name }
    val shown = remember(options, openingOrder, query) {
        val rank = openingOrder.orEmpty().withIndex().associate { it.value to it.index }
        options.sortedBy { rank[it.card.lorebook.name] ?: Int.MAX_VALUE }
            .filter { query.isBlank() || it.card.lorebook.name.contains(query.trim(), ignoreCase = true) }
    }
    // Only new picks count: one the list now shows as tied (added elsewhere) drops out.
    val newPicks = picked.filterTo(HashSet()) { name -> options.any { it.card.lorebook.name == name && !it.isTied } }
    Column(modifier = Modifier.padding(bottom = 16.dp).imePadding()) {
        SheetHeader(query = query, onQueryChange = onQueryChange, errorMessage = errorMessage)
        when {
            options.isEmpty() -> SheetMessage(stringResource(R.string.character_lorebooks_none))
            shown.isEmpty() -> SheetMessage(stringResource(R.string.character_lorebooks_no_match))
            else -> LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                items(shown, key = { it.card.lorebook.name }) { option ->
                    val name = option.card.lorebook.name
                    AddRow(
                        option = option,
                        checked = option.isTied || name in newPicks,
                        enabled = !isAdding && !option.isPrimary,
                        onCheckedChange = { checked ->
                            when {
                                option.isTied && !checked -> onUntie(name)
                                checked -> onPickedChange(newPicks + name)
                                else -> onPickedChange(newPicks - name)
                            }
                        }
                    )
                }
            }
        }
        AddButton(count = newPicks.size, isAdding = isAdding, onClick = { onAdd(newPicks) })
    }
}

@Composable
private fun SheetHeader(query: String, onQueryChange: (String) -> Unit, errorMessage: String?) {
    Text(
        text = stringResource(R.string.character_lorebooks_add),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() }
    )
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.lorebooks_search)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    )
    if (errorMessage != null) {
        Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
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

/** Cover, name, "Primary · in the card" or the entry count, and a checkbox; the whole row is the target. */
@Composable
private fun AddRow(option: AddLorebookOption, checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    LorebookRow(
        card = option.card,
        supportingText = if (option.isPrimary) stringResource(R.string.character_lorebooks_in_card)
        else entryCountLabel(option.card.lorebook.entryCount),
        coverWidth = 48.dp,
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
    ) {
        // The row handles the tap; the checkbox only shows the state.
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun AddButton(count: Int, isAdding: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = count > 0 && !isAdding,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        if (isAdding) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(
                if (count == 0) stringResource(R.string.character_lorebooks_add)
                else stringResource(R.string.character_lorebooks_add_count, count)
            )
        }
    }
}

private fun previewOption(name: String, tied: Boolean = false, primary: Boolean = false) = AddLorebookOption(
    card = LorebookCard(Lorebook(name, 6, false, emptyList(), emptyList()), emptyList()),
    isTied = tied,
    isPrimary = primary
)

@Preview(name = "Add sheet · light", showBackground = true)
@Preview(name = "Add sheet · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AddLorebooksContentPreview() {
    TravelingTavernTheme {
        AddLorebooksContent(
            options = listOf(
                previewOption("Harbor City", tied = true, primary = true),
                previewOption("Quinn Family History", tied = true),
                previewOption("Old Docks")
            ),
            query = "",
            onQueryChange = {},
            picked = setOf("Old Docks"),
            onPickedChange = {},
            onAdd = {},
            onUntie = {}
        )
    }
}
