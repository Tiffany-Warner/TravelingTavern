package com.tiffles.travelingtavern.ui.chat.display.background

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackground
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.PictureSheetTitle
import com.tiffles.travelingtavern.ui.components.SheetOptionRow
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The taps in the background's sheet and in the question before it is removed. */
data class ChatBackgroundActions(
    val onEdit: () -> Unit = {},
    val onChoosePhoto: () -> Unit = {},
    val onBrowseFiles: () -> Unit = {},
    val onUsePortrait: () -> Unit = {},
    val onAskToRemove: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onCancelRemove: () -> Unit = {},
    val onDismiss: () -> Unit = {}
)

/** The sheet and the red dialog, each only while [state] has it open. [windowAspect]: the window's width divided by its height. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatBackgroundDialogs(state: ChatBackgroundUiState, windowAspect: Float, actions: ChatBackgroundActions) {
    if (state.isSheetOpen) {
        ModalBottomSheet(onDismissRequest = actions.onDismiss, sheetState = rememberExpandedSheetState()) {
            ChatBackgroundSheetContent(state, windowAspect, actions)
        }
    }
    if (state.isRemoving) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.chat_background_remove_title),
            warning = null,
            message = stringResource(R.string.chat_background_remove_message),
            confirmLabel = stringResource(R.string.chat_background_remove_action),
            onConfirm = actions.onRemove,
            onDismiss = actions.onCancelRemove
        )
    }
}

/** The background as it shows, once there is one, with Edit and Remove; and where another one can come from. */
@Composable
internal fun ChatBackgroundSheetContent(state: ChatBackgroundUiState, windowAspect: Float, actions: ChatBackgroundActions) {
    val name = state.characterName
    val isEnabled = !state.isWorking
    val color = MaterialTheme.colorScheme.onSurface
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        PictureSheetTitle(stringResource(R.string.chat_background_title))
        Text(
            text = if (name.isEmpty()) stringResource(R.string.chat_background_detail) else stringResource(R.string.chat_background_detail_name, name),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        state.background?.let {
            AsyncImage(
                model = it.pictureUri,
                contentDescription = stringResource(R.string.chat_background_picture),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .padding(vertical = 8.dp)
                    .heightIn(max = PICTURE_HEIGHT)
                    .aspectRatio(windowAspect, matchHeightConstraintsFirst = windowAspect < 1f)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .align(Alignment.CenterHorizontally)
            )
        }
        if (state.isWorking) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
        state.problem?.let { ErrorLine(stringResource(it.textRes()), Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
        if (state.background != null) SheetOptionRow(R.drawable.ic_edit, stringResource(R.string.chat_background_edit), color, isEnabled, actions.onEdit)
        SheetOptionRow(R.drawable.ic_photo_library, stringResource(R.string.picture_choose_photos), color, isEnabled, actions.onChoosePhoto)
        SheetOptionRow(R.drawable.ic_folder_open, stringResource(R.string.picture_browse_files), color, isEnabled, actions.onBrowseFiles)
        if (state.portraitUrl != null && name.isNotEmpty()) {
            SheetOptionRow(R.drawable.ic_person_outline, stringResource(R.string.chat_background_use_portrait, name), color, isEnabled, actions.onUsePortrait)
        }
        if (state.background != null) {
            SheetOptionRow(
                R.drawable.ic_delete, stringResource(R.string.chat_background_remove), MaterialTheme.colorScheme.error, isEnabled, actions.onAskToRemove
            )
        }
    }
}

private fun ChatBackgroundProblem.textRes(): Int = when (this) {
    ChatBackgroundProblem.Unreadable -> R.string.chat_background_unreadable
    ChatBackgroundProblem.NotSaved -> R.string.chat_background_not_saved
    ChatBackgroundProblem.NotRemoved -> R.string.chat_background_not_removed
}

private val PICTURE_HEIGHT = 200.dp

@Preview(name = "With one · light", showBackground = true)
@Preview(name = "With one · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatBackgroundSheetPreview() = TravelingTavernTheme {
    Surface {
        ChatBackgroundSheetContent(
            ChatBackgroundUiState("Ivy", ChatBackground("file:///a", "file:///b", PhotoCrop.Full, originalAspect = 1f, brightness = 1f), portraitUrl = "portrait"),
            windowAspect = 9f / 20f,
            actions = ChatBackgroundActions()
        )
    }
}

@Preview(name = "Without one", showBackground = true)
@Composable
private fun ChatBackgroundSheetEmptyPreview() = TravelingTavernTheme {
    Surface {
        ChatBackgroundSheetContent(
            ChatBackgroundUiState("Ivy", portraitUrl = "portrait", problem = ChatBackgroundProblem.Unreadable), 9f / 20f, ChatBackgroundActions()
        )
    }
}
