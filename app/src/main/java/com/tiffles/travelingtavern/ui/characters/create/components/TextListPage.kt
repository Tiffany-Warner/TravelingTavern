package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.ui.characters.create.CharacterTextList
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterUiState
import com.tiffles.travelingtavern.ui.components.FieldLabel
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * [list]'s texts, each on a card of its own, to edit, add and delete. Changes go into the form as they
 * are typed; nothing is saved here. Deleting one that holds text asks first.
 */
@Composable
fun TextListPage(
    list: CharacterTextList,
    uiState: CreateCharacterUiState,
    onFormChange: (CharacterCard) -> Unit,
    onInfo: (CharacterInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val texts = list.textsIn(uiState.form)
    fun change(changed: List<String>) = onFormChange(list.withTexts(uiState.form, changed))
    val itemKeys = remember(list) { ItemKeys() }
    var deleting by rememberSaveable(list) { mutableStateOf<Int?>(null) }
    fun delete(index: Int) {
        itemKeys.removeAt(index)
        change(texts.filterIndexed { i, _ -> i != index })
    }
    val scroll = rememberScrollState()
    ScrollToAdded(texts.size) { scroll.animateScrollTo(scroll.maxValue) }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Intro(list, isEditing = uiState.isEditing)
        if (texts.isEmpty()) NoTexts(list)
        val keys = itemKeys.forSize(texts.size)
        texts.forEachIndexed { index, text ->
            key(keys[index]) {
                TextCard(
                    list = list,
                    number = index + list.firstNumber,
                    text = text,
                    tokens = uiState.tokensIn(text),
                    onTextChange = { new -> change(texts.mapIndexed { i, old -> if (i == index) new else old }) },
                    onDelete = { if (list.isEmpty(text)) delete(index) else deleting = index },
                    onInfo = onInfo
                )
            }
        }
        AddButton(list, onClick = { change(texts + list.newText) })
    }
    deleting?.takeIf { it < texts.size }?.let { index ->
        ConfirmDialog(
            title = stringResource(list.deleteTitle, index + list.firstNumber),
            message = stringResource(R.string.character_list_delete_message),
            confirmLabel = stringResource(R.string.lorebook_delete_action),
            onConfirm = {
                deleting = null
                delete(index)
            },
            onDismiss = { deleting = null },
            destructive = true
        )
    }
}

/** Back to the form, with the changes kept. */
@Composable
fun DoneBar(onDone: () -> Unit) {
    FormBottomBar { Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.character_list_done)) } }
}

/** Brings a card that was just added into view, once it is laid out. */
@Composable
private fun ScrollToAdded(size: Int, scrollToEnd: suspend () -> Unit) {
    var lastSize by remember { mutableIntStateOf(size) }
    LaunchedEffect(size) {
        val added = size > lastSize
        lastSize = size
        if (added) {
            withFrameNanos {}
            scrollToEnd()
        }
    }
}

@Composable
private fun Intro(list: CharacterTextList, isEditing: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        QuietText(stringResource(list.intro))
        if (isEditing) QuietText(stringResource(R.string.character_list_saved_later))
    }
}

@Composable
private fun QuietText(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun NoTexts(list: CharacterTextList) {
    Text(
        stringResource(list.empty),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
    )
}

@Composable
private fun TextCard(
    list: CharacterTextList,
    number: Int,
    text: String,
    tokens: Int?,
    onTextChange: (String) -> Unit,
    onDelete: () -> Unit,
    onInfo: (CharacterInfo) -> Unit
) {
    val label = stringResource(list.item, number)
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FieldLabel(label, modifier = Modifier.weight(1f))
                tokens?.takeUnless { list.isEmpty(text) }?.let { TokenCountText(it) }
                IconButton(onClick = onDelete) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(list.deleteItem, number))
                }
            }
            LongTextField(
                value = text,
                onValueChange = onTextChange,
                label = label,
                showLabel = false,
                minLines = CARD_LINES,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                focusedActions = { insert -> NameChips(onInsert = insert, onInfo = onInfo) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun AddButton(list: CharacterTextList, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(list.add))
    }
}

/** A key per card that stays with its text when one above it is deleted. */
private class ItemKeys {
    private var next = 0
    private val keys = mutableListOf<Int>()

    /** [size] keys: new ones at the end for items that were added. */
    fun forSize(size: Int): List<Int> {
        while (keys.size < size) keys.add(next++)
        while (keys.size > size) keys.removeAt(keys.lastIndex)
        return keys.toList()
    }

    fun removeAt(index: Int) {
        if (index in keys.indices) keys.removeAt(index)
    }
}

private const val CARD_LINES = 4

@Preview(name = "Greetings · light", showBackground = true)
@Preview(name = "Greetings · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun GreetingsPagePreview() {
    val greetings = listOf("*Rain hammers the shutters.* \"Power's out,\" {{char}} calls.", "*A note is taped to the bakery door.*")
    TravelingTavernTheme {
        Surface {
            TextListPage(
                list = CharacterTextList.Greetings,
                uiState = CreateCharacterUiState(form = CharacterCard(otherGreetings = greetings), listCounts = mapOf(greetings[0] to 30)),
                onFormChange = {},
                onInfo = {}
            )
        }
    }
}

@Preview(name = "No examples, Edit", showBackground = true)
@Composable
private fun NoExamplesPagePreview() {
    TravelingTavernTheme {
        Surface {
            TextListPage(
                list = CharacterTextList.Examples,
                uiState = CreateCharacterUiState(editingId = "Juniper Hale.png"),
                onFormChange = {},
                onInfo = {}
            )
        }
    }
}
