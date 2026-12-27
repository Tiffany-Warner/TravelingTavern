package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The Picture sheet shared by every screen that has a picture (a lorebook's cover, a persona's
 * picture). While [isWorking] it can't be swiped away. [content] is usually [PictureOptions].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PictureSheet(isWorking: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val working by rememberUpdatedState(isWorking)
    val sheetState = rememberModalBottomSheetState(confirmValueChange = { it != SheetValue.Hidden || !working })
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, content = content)
}

/**
 * The Picture sheet's rows: Choose from photos (the photo picker), Browse files (the file
 * browser, for pictures outside the photo library), Generate a picture (only with [onGenerate]: a character's, once
 * pictures are set up), Use a character's picture (only with
 * [onUseCharacter]), Use default picture (only with [onUseDefault]: Create a character, after a
 * pick, to go back to SillyTavern's default avatar; nothing saved, so no dialog), then Remove
 * picture in red (only with [onRemove], which callers pass only when there is a picture). While
 * [isWorking] none of them can be tapped.
 */
@Composable
fun PictureOptions(
    isWorking: Boolean,
    onChoosePhoto: () -> Unit,
    onBrowseFiles: () -> Unit,
    onGenerate: (() -> Unit)? = null,
    onUseCharacter: (() -> Unit)? = null,
    onUseDefault: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        PictureSheetTitle(stringResource(R.string.picture_title))
        PictureOptionRow(R.drawable.ic_photo_library, R.string.picture_choose_photos, isWorking, onChoosePhoto)
        PictureOptionRow(R.drawable.ic_folder_open, R.string.picture_browse_files, isWorking, onBrowseFiles)
        if (onGenerate != null) {
            PictureOptionRow(R.drawable.ic_auto_fix_high, R.string.own_picture_title, isWorking, onGenerate)
        }
        if (onUseCharacter != null) {
            PictureOptionRow(R.drawable.ic_people_outline, R.string.picture_use_character, isWorking, onUseCharacter)
        }
        if (onUseDefault != null) {
            PictureOptionRow(R.drawable.ic_person_outline, R.string.picture_use_default, isWorking, onUseDefault)
        }
        if (onRemove != null) {
            SheetOptionRow(
                iconRes = R.drawable.ic_delete,
                label = stringResource(R.string.picture_remove),
                color = MaterialTheme.colorScheme.error,
                enabled = !isWorking,
                onClick = onRemove
            )
        }
    }
}

@Composable
private fun PictureOptionRow(@DrawableRes iconRes: Int, @StringRes labelRes: Int, isWorking: Boolean, onClick: () -> Unit) {
    SheetOptionRow(
        iconRes = iconRes,
        label = stringResource(labelRes),
        color = MaterialTheme.colorScheme.onSurface,
        enabled = !isWorking,
        onClick = onClick
    )
}

/** A Picture sheet page's title (a TalkBack heading). */
@Composable
fun PictureSheetTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(vertical = 8.dp).semantics { heading() }
    )
}

@Preview(name = "Picture options · light", showBackground = true)
@Preview(name = "Picture options · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PictureOptionsPreview() {
    TravelingTavernTheme {
        PictureOptions(isWorking = false, onChoosePhoto = {}, onBrowseFiles = {}, onUseCharacter = {}, onRemove = {})
    }
}

@Preview(name = "Picture options · no character, no picture", showBackground = true)
@Composable
private fun PictureOptionsPhotosOnlyPreview() {
    TravelingTavernTheme {
        PictureOptions(isWorking = false, onChoosePhoto = {}, onBrowseFiles = {})
    }
}
