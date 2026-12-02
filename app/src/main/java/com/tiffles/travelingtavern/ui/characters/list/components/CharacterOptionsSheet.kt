package com.tiffles.travelingtavern.ui.characters.list.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.ui.components.CharacterAvatar
import com.tiffles.travelingtavern.ui.components.SheetOptionRow
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Long press options for a Characters card: Edit character and Delete character, like the Chats
 * list's sheet. [canDelete] is false while a reply generates.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterOptionsSheet(
    character: CharacterSummary,
    canDelete: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        CharacterOptionsContent(character = character, canDelete = canDelete, onEdit = onEdit, onDelete = onDelete)
    }
}

/** The sheet's content: the character's avatar and name, then Edit character and Delete character. */
@Composable
fun CharacterOptionsContent(
    character: CharacterSummary,
    canDelete: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CharacterAvatar(imageUrl = character.avatarUrl, name = character.name)
            Text(
                text = character.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        SheetOptionRow(
            iconRes = R.drawable.ic_edit,
            label = stringResource(R.string.edit_character_menu),
            color = MaterialTheme.colorScheme.onSurface,
            enabled = true,
            onClick = onEdit
        )
        SheetOptionRow(
            iconRes = R.drawable.ic_delete,
            label = stringResource(R.string.delete_character_menu),
            color = MaterialTheme.colorScheme.error,
            enabled = canDelete,
            onClick = onDelete
        )
    }
}

@Preview(name = "Character options · light", showBackground = true)
@Preview(name = "Character options · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterOptionsPreview() {
    TravelingTavernTheme {
        CharacterOptionsContent(
            character = CharacterSummary("Seraphina.png", "Seraphina", "", "", null),
            canDelete = true,
            onEdit = {},
            onDelete = {}
        )
    }
}
