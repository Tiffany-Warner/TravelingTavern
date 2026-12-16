package com.tiffles.travelingtavern.ui.chat.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.ui.chat.ChatLorebookConfirm
import com.tiffles.travelingtavern.ui.chat.ChatLorebookError
import com.tiffles.travelingtavern.ui.chat.ChatLorebookNote
import com.tiffles.travelingtavern.ui.chat.ChatLorebookOption
import com.tiffles.travelingtavern.ui.chat.ChatLorebookUiState
import com.tiffles.travelingtavern.ui.components.LorebookRow
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.components.entryCountLabel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The chat's lorebook sheet from Chat's ⋮: the chat's lorebook on top with Remove, then every
 * other lorebook to pick from. Its confirmation dialogs show over it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatLorebookSheet(
    state: ChatLorebookUiState,
    onPick: (name: String) -> Unit,
    onRemove: () -> Unit,
    onConfirm: () -> Unit,
    onCancelConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    // Expanded only, as the other lorebook sheets: a half-open sheet would put the search field under the keyboard.
    // It can be closed while a change saves; the save goes on.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
    ) {
        ChatLorebookContent(state = state, query = query, onQueryChange = { query = it }, onPick = onPick, onRemove = onRemove)
    }
    state.confirm?.let { ChatLorebookConfirmDialog(confirm = it, onConfirm = onConfirm, onDismiss = onCancelConfirm) }
}

/** The sheet's content: header, the chat's lorebook, search, the other lorebooks and the footer line. */
@Composable
fun ChatLorebookContent(
    state: ChatLorebookUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onPick: (name: String) -> Unit,
    onRemove: () -> Unit
) {
    val shown = remember(state.options, query) {
        state.options.filter { query.isBlank() || it.card.lorebook.name.contains(query.trim(), ignoreCase = true) }
    }
    Column(modifier = Modifier.padding(bottom = 16.dp).imePadding()) {
        SheetTitle(stringResource(R.string.chat_lorebook_title))
        state.error?.let { ErrorLine(it) }
        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }
        if (state.error == ChatLorebookError.LoadFailed || state.error == ChatLorebookError.NotOpen) return@Column
        CurrentLorebook(state = state, onRemove = onRemove)
        SheetTitle(stringResource(if (state.current == null) R.string.chat_lorebook_choose else R.string.chat_lorebook_choose_other))
        SearchField(query = query, onQueryChange = onQueryChange)
        when {
            state.options.isEmpty() -> SheetMessage(stringResource(R.string.character_lorebooks_none))
            shown.isEmpty() -> SheetMessage(stringResource(R.string.character_lorebooks_no_match))
            else -> LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                items(shown, key = { it.card.lorebook.name }) { option ->
                    OptionRow(
                        option = option,
                        characterName = state.characterName,
                        isSaving = state.savingName == option.card.lorebook.name,
                        enabled = !state.isSaving,
                        onPick = onPick
                    )
                }
            }
        }
        if (state.current != null) {
            Text(
                text = stringResource(R.string.chat_lorebook_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

/** The chat's lorebook in the accent container with Remove (Saving while it is removed), or one line when it has none. */
@Composable
private fun CurrentLorebook(state: ChatLorebookUiState, onRemove: () -> Unit) {
    val current = state.current
    if (current == null) {
        SheetMessage(stringResource(R.string.chat_lorebook_none))
        return
    }
    val removeLabel = stringResource(R.string.chat_lorebook_remove_named, current.lorebook.name)
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        LorebookRow(
            card = current,
            supportingText = entryCountLabel(current.lorebook.entryCount),
            extraText = if (state.memoryBooks) stringResource(R.string.chat_lorebook_memory_books) else null,
            coverWidth = 48.dp
        ) {
            if (state.savingName == current.lorebook.name) {
                SavingLabel()
            } else {
                TextButton(
                    onClick = onRemove,
                    enabled = !state.isSaving,
                    modifier = Modifier.semantics { contentDescription = removeLabel }
                ) {
                    Text(stringResource(R.string.chat_lorebook_remove))
                }
            }
        }
    }
}

/**
 * A lorebook to pick, with its note when it is already in every chat; the whole row is the target.
 * [isSaving]: it is the book being set, so it shows Saving.
 */
@Composable
private fun OptionRow(
    option: ChatLorebookOption,
    characterName: String,
    isSaving: Boolean,
    enabled: Boolean,
    onPick: (String) -> Unit
) {
    val name = option.card.lorebook.name
    LorebookRow(
        card = option.card,
        supportingText = entryCountLabel(option.card.lorebook.entryCount),
        extraText = when (option.note) {
            ChatLorebookNote.Character -> stringResource(R.string.chat_lorebook_note_character, characterName)
            ChatLorebookNote.Global -> stringResource(R.string.chat_lorebook_note_global)
            ChatLorebookNote.None -> null
        },
        coverWidth = 48.dp,
        modifier = Modifier.clickable(enabled = enabled, role = Role.Button) { onPick(name) }
    ) {
        if (isSaving) SavingLabel()
    }
}

@Composable
private fun SavingLabel() {
    Text(
        text = stringResource(R.string.chat_lorebook_saving),
        style = MaterialTheme.typography.labelLarge
    )
}

@Composable
private fun SheetTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() }
    )
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.lorebooks_search)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun ErrorLine(error: ChatLorebookError) {
    Text(
        text = stringResource(
            when (error) {
                ChatLorebookError.LoadFailed -> R.string.chat_lorebook_load_failed
                ChatLorebookError.Failed -> R.string.chat_lorebook_failed
                ChatLorebookError.Busy -> R.string.chat_lorebook_busy
                ChatLorebookError.NotOpen -> R.string.chat_lorebook_not_open
            }
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    )
}

@Composable
private fun SheetMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

/** Replace warns (with the Memory Books line when it saves into the chat's lorebook); Remove confirms. */
@Composable
fun ChatLorebookConfirmDialog(confirm: ChatLorebookConfirm, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    when (confirm) {
        is ChatLorebookConfirm.Replace -> ConfirmDialog(
            title = stringResource(R.string.chat_lorebook_replace_title),
            message = stringResource(R.string.chat_lorebook_replace_message, confirm.old, confirm.new),
            note = if (confirm.memoryBooks) stringResource(R.string.chat_lorebook_replace_memory_books, confirm.new) else null,
            confirmLabel = stringResource(R.string.chat_lorebook_replace_action),
            onConfirm = onConfirm,
            onDismiss = onDismiss
        )
        is ChatLorebookConfirm.Remove -> ConfirmDialog(
            title = stringResource(R.string.chat_lorebook_remove_title, confirm.name),
            message = stringResource(R.string.lorebook_untie_message),
            confirmLabel = stringResource(R.string.chat_lorebook_remove),
            onConfirm = onConfirm,
            onDismiss = onDismiss
        )
    }
}

private fun previewCard(name: String, global: Boolean = false, characterIds: List<String> = emptyList()) =
    LorebookCard(Lorebook(name, 6, global, characterIds, emptyList()), emptyList())

@Preview(name = "Chat lorebook · light", showBackground = true)
@Preview(name = "Chat lorebook · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatLorebookContentPreview() {
    TravelingTavernTheme {
        Surface {
            ChatLorebookContent(
                state = ChatLorebookUiState(
                    isOpen = true,
                    current = previewCard("Rowan's Memories"),
                    memoryBooks = true,
                    characterName = "Rowan",
                    options = listOf(
                        ChatLorebookOption(previewCard("Harbor City", characterIds = listOf("rowan.png")), ChatLorebookNote.Character),
                        ChatLorebookOption(previewCard("World Rules", global = true), ChatLorebookNote.Global),
                        ChatLorebookOption(previewCard("Old Docks"), ChatLorebookNote.None)
                    )
                ),
                query = "",
                onQueryChange = {},
                onPick = {},
                onRemove = {}
            )
        }
    }
}

@Preview(name = "Chat lorebook, none · light", showBackground = true)
@Composable
private fun ChatLorebookContentNonePreview() {
    TravelingTavernTheme {
        Surface {
            ChatLorebookContent(
                state = ChatLorebookUiState(isOpen = true, options = listOf(ChatLorebookOption(previewCard("Old Docks"), ChatLorebookNote.None))),
                query = "",
                onQueryChange = {},
                onPick = {},
                onRemove = {}
            )
        }
    }
}

@Preview(name = "Remove dialog · light", showBackground = true)
@Composable
private fun ChatLorebookRemovePreview() {
    TravelingTavernTheme {
        ChatLorebookConfirmDialog(ChatLorebookConfirm.Remove("Old Docks"), onConfirm = {}, onDismiss = {})
    }
}

@Preview(name = "Replace dialog · light", showBackground = true)
@Composable
private fun ChatLorebookReplacePreview() {
    TravelingTavernTheme {
        ChatLorebookConfirmDialog(ChatLorebookConfirm.Replace("Old Docks", "Harbor City", memoryBooks = true), onConfirm = {}, onDismiss = {})
    }
}
