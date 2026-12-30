package com.tiffles.travelingtavern.ui.chat.display.background

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.components.CropFrame
import com.tiffles.travelingtavern.ui.components.PhotoCropDialog
import com.tiffles.travelingtavern.ui.components.SettingsCard
import com.tiffles.travelingtavern.ui.components.rememberImagePickers
import com.tiffles.travelingtavern.ui.components.settingsCardTitleStyle
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The card Background on Chat display, with its sheet, the crop screen and the question before the picture is removed. */
@Composable
fun ChatBackgroundHost(viewModel: ChatBackgroundViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pickers = rememberImagePickers(viewModel::onPicked)
    ChatBackgroundSection(state.characterName, state.background?.pictureUri, onOpen = viewModel::open)
    // The picture fills the whole window, behind the bars too.
    val window = LocalWindowInfo.current.containerSize
    val windowAspect = if (window.width > 0 && window.height > 0) window.width.toFloat() / window.height else DEFAULT_ASPECT
    ChatBackgroundDialogs(
        state = state,
        windowAspect = windowAspect,
        actions = ChatBackgroundActions(
            onEdit = viewModel::edit,
            onChoosePhoto = pickers::choosePhoto,
            onBrowseFiles = pickers::browseFiles,
            onUsePortrait = viewModel::usePortrait,
            onAskToRemove = viewModel::askToRemove,
            onRemove = viewModel::remove,
            onCancelRemove = viewModel::cancelRemove,
            onDismiss = viewModel::close
        )
    )
    state.crop?.let { crop ->
        PhotoCropDialog(
            imageUri = crop.uri,
            frameAspect = windowAspect,
            onUse = viewModel::onCropped,
            onCancel = viewModel::cancelCrop,
            initialFrame = crop.edited?.let { CropFrame.fromCrop(it.crop, it.originalAspect, windowAspect) } ?: CropFrame()
        )
    }
}

/** The card itself: what the background is for, and a small copy of it once there is one. The whole card is one button. */
@Composable
fun ChatBackgroundSection(characterName: String, pictureUri: String?, onOpen: () -> Unit) = SettingsCard(title = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.chat_background_title), style = settingsCardTitleStyle)
            Text(
                text = if (characterName.isEmpty()) stringResource(R.string.chat_background_line) else stringResource(R.string.chat_background_line_name, characterName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        pictureUri?.let {
            AsyncImage(
                model = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(40.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private const val DEFAULT_ASPECT = 9f / 20f

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatBackgroundSectionPreview() = TravelingTavernTheme {
    Surface { ChatBackgroundSection("Ivy", pictureUri = "file:///picture", onOpen = {}) }
}
