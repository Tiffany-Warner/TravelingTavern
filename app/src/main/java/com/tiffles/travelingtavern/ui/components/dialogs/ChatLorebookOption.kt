package com.tiffles.travelingtavern.ui.components.dialogs

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.DeletableLorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookUse
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The delete dialog's part about the chat's lorebook: a checkbox when it can go too, else one line
 * that says why it stays. Nothing for a chat without a lorebook.
 */
@Composable
fun ChatLorebookOption(choice: ChatLorebookChoice, isEnabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    when (val found = choice.found) {
        null -> QuietLine(stringResource(R.string.chat_delete_lorebook_checking))
        DeletableLorebook.None -> Unit
        DeletableLorebook.Unknown -> QuietLine(stringResource(R.string.chat_delete_lorebook_unknown))
        is DeletableLorebook.InUse -> QuietLine(stringResource(found.usedBy.textRes(), found.name))
        is DeletableLorebook.Unused -> LorebookCheckbox(found, choice.isChecked, isEnabled, onCheckedChange)
    }
}

@Composable
private fun LorebookCheckbox(found: DeletableLorebook.Unused, isChecked: Boolean, isEnabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = isChecked, enabled = isEnabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .heightIn(min = 48.dp)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = isChecked, onCheckedChange = null, enabled = isEnabled)
        Column {
            Text(
                text = stringResource(R.string.chat_delete_lorebook, found.name),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(text = found.contentText(), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** What goes with the lorebook: "9 memories and 3 other entries. They can't be brought back." */
@Composable
private fun DeletableLorebook.Unused.contentText(): String {
    val memoriesText = pluralStringResource(R.plurals.chat_delete_lorebook_memories, memories, memories)
    val what = when {
        memories == 0 && otherEntries == 0 -> return stringResource(R.string.chat_delete_lorebook_empty)
        otherEntries == 0 -> memoriesText
        memories == 0 -> pluralStringResource(R.plurals.chat_delete_lorebook_entries, otherEntries, otherEntries)
        else -> stringResource(
            R.string.chat_delete_lorebook_both,
            memoriesText,
            pluralStringResource(R.plurals.chat_delete_lorebook_other_entries, otherEntries, otherEntries)
        )
    }
    return stringResource(R.string.chat_delete_lorebook_for_good, what)
}

@Composable
private fun QuietLine(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    modifier = Modifier.padding(top = 8.dp)
)

private fun LorebookUse.textRes(): Int = when (this) {
    LorebookUse.AllChats -> R.string.chat_delete_lorebook_all_chats
    LorebookUse.Character -> R.string.chat_delete_lorebook_character
    LorebookUse.Persona -> R.string.chat_delete_lorebook_persona
    LorebookUse.OtherChat -> R.string.chat_delete_lorebook_other_chat
    LorebookUse.MemoryBooks -> R.string.chat_delete_lorebook_busy
}

@Preview(name = "Chat's lorebook · light", showBackground = true)
@Preview(name = "Chat's lorebook · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatLorebookOptionPreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp)) {
                val unused = DeletableLorebook.Unused("Harbor Story", memories = 9, otherEntries = 0)
                ChatLorebookOption(ChatLorebookChoice(unused), isEnabled = true, onCheckedChange = {})
                ChatLorebookOption(ChatLorebookChoice(unused, isChecked = true), isEnabled = true, onCheckedChange = {})
                ChatLorebookOption(
                    ChatLorebookChoice(DeletableLorebook.InUse("Harbor Story", LorebookUse.OtherChat)), isEnabled = true, onCheckedChange = {}
                )
            }
        }
    }
}
