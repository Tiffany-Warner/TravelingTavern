package com.tiffles.travelingtavern.ui.lorebooks.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.CharacterSummary
import com.tiffles.travelingtavern.ui.components.CharacterAvatar
import com.tiffles.travelingtavern.ui.components.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.components.SheetOptionRow
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Which part of the Picture sheet shows. */
enum class PictureSheetPage {
    /** Choose photo, Browse files, Use a character's picture, and Remove picture when there is one. */
    Options,

    /** The characters to take a picture from. */
    Characters
}

/**
 * A lorebook's Picture sheet (detail ⋮ → Picture). [page] picks between its options and the
 * character list. While [isWorking] nothing in it can be tapped, and it can't be swiped away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LorebookPictureSheet(
    page: PictureSheetPage,
    hasPicture: Boolean,
    characters: List<CharacterSummary>,
    isWorking: Boolean,
    onChoosePhoto: () -> Unit,
    onBrowseFiles: () -> Unit,
    onUseCharacter: () -> Unit,
    onPickCharacter: (CharacterSummary) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val working by rememberUpdatedState(isWorking)
    val sheetState = rememberModalBottomSheetState(confirmValueChange = { it != SheetValue.Hidden || !working })
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        when (page) {
            PictureSheetPage.Options -> LorebookPictureOptions(hasPicture, isWorking, onChoosePhoto, onBrowseFiles, onUseCharacter, onRemove)
            PictureSheetPage.Characters -> PictureCharacterList(characters, isWorking, onPickCharacter)
        }
    }
}

/**
 * The sheet's options: Choose photo (the photo picker), Browse files (the file browser, for
 * pictures outside the photo library), Use a character's picture, then Remove picture (only when it has one).
 */
@Composable
fun LorebookPictureOptions(
    hasPicture: Boolean,
    isWorking: Boolean,
    onChoosePhoto: () -> Unit,
    onBrowseFiles: () -> Unit,
    onUseCharacter: () -> Unit,
    onRemove: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        SheetTitle(stringResource(R.string.lorebook_picture))
        SheetOptionRow(
            iconRes = R.drawable.ic_photo_library,
            label = stringResource(R.string.lorebook_picture_choose_photo),
            color = MaterialTheme.colorScheme.onSurface,
            enabled = !isWorking,
            onClick = onChoosePhoto
        )
        SheetOptionRow(
            iconRes = R.drawable.ic_folder_open,
            label = stringResource(R.string.picture_browse_files),
            color = MaterialTheme.colorScheme.onSurface,
            enabled = !isWorking,
            onClick = onBrowseFiles
        )
        SheetOptionRow(
            iconRes = R.drawable.ic_people_outline,
            label = stringResource(R.string.lorebook_picture_use_character),
            color = MaterialTheme.colorScheme.onSurface,
            enabled = !isWorking,
            onClick = onUseCharacter
        )
        if (hasPicture) {
            SheetOptionRow(
                iconRes = R.drawable.ic_delete,
                label = stringResource(R.string.lorebook_picture_remove),
                color = MaterialTheme.colorScheme.error,
                enabled = !isWorking,
                onClick = onRemove
            )
        }
    }
}

/** Every character, as listed by the caller (attached ones first); a tap uses that one's picture. */
@Composable
fun PictureCharacterList(
    characters: List<CharacterSummary>,
    isWorking: Boolean,
    onPick: (CharacterSummary) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        SheetTitle(stringResource(R.string.lorebook_picture_use_character), Modifier.padding(horizontal = 16.dp))
        if (characters.isEmpty()) {
            Text(
                text = stringResource(R.string.lorebook_picture_no_characters),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
        LazyColumn {
            items(characters, key = { it.id }) { character ->
                PictureCharacterRow(character, enabled = !isWorking, onClick = { onPick(character) })
            }
        }
    }
}

@Composable
private fun PictureCharacterRow(character: CharacterSummary, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CharacterAvatar(imageUrl = character.avatarUrl, name = character.name, size = 40.dp)
        Text(
            text = character.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SheetTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(vertical = 8.dp).semantics { heading() }
    )
}

/**
 * Asks before removing [lorebookName]'s picture (every remove asks first); for a photo
 * ([isPhoto]) it says the file is deleted. While [isWorking] it stays open with its buttons disabled.
 */
@Composable
fun RemovePictureDialog(
    lorebookName: String,
    isPhoto: Boolean,
    isWorking: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    ConfirmDeleteDialog(
        title = stringResource(R.string.lorebook_picture_remove_title),
        warning = stringResource(R.string.lorebook_picture_remove_warning, lorebookName),
        message = stringResource(
            if (isPhoto) R.string.lorebook_picture_remove_photo_message else R.string.lorebook_picture_remove_character_message
        ),
        confirmLabel = stringResource(R.string.lorebook_picture_remove_action),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        isWorking = isWorking
    )
}

private const val DISABLED_ALPHA = 0.38f

@Preview(name = "Picture options · light", showBackground = true)
@Preview(name = "Picture options · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LorebookPictureOptionsPreview() {
    TravelingTavernTheme {
        LorebookPictureOptions(hasPicture = true, isWorking = false, onChoosePhoto = {}, onBrowseFiles = {}, onUseCharacter = {}, onRemove = {})
    }
}

@Preview(name = "Remove picture", showBackground = true)
@Preview(name = "Remove picture · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RemovePictureDialogPreview() {
    TravelingTavernTheme {
        RemovePictureDialog(lorebookName = "Eldoria", isPhoto = true, isWorking = false, onConfirm = {}, onDismiss = {})
    }
}

@Preview(name = "Picture characters", showBackground = true)
@Composable
private fun PictureCharacterListPreview() {
    TravelingTavernTheme {
        PictureCharacterList(
            characters = listOf("Seraphina", "Bob").map { CharacterSummary("$it.png", it, "", "", null) },
            isWorking = false,
            onPick = {}
        )
    }
}
