package com.tiffles.travelingtavern.ui.chat.visualnovel

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.data.bridge.PageVisualNovel
import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.NeutralTint
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.ui.characters.create.components.CHARACTER_PICTURE_RATIO
import com.tiffles.travelingtavern.ui.chat.ChatUiState
import com.tiffles.travelingtavern.ui.chat.visualnovel.components.VisualNovelIntroSheet
import com.tiffles.travelingtavern.ui.components.PhotoCropDialog
import com.tiffles.travelingtavern.ui.components.PictureOptions
import com.tiffles.travelingtavern.ui.components.PictureSheet
import com.tiffles.travelingtavern.ui.components.rememberImagePickers

/**
 * What lies behind the chat now: null with the mode off, while messages are chosen, in a window that isn't [isTallEnough], and
 * while something else than the chat shows. The picture itself comes with the chat, so it is never behind another character's.
 */
fun VisualNovelUiState.sceneOf(chat: ChatUiState, isPicking: Boolean, isTallEnough: Boolean): VisualNovelScene? {
    val look = settings?.takeIf { it.isOn } ?: return null
    if (isPicking || !isTallEnough) return null
    if (chat !is ChatUiState.Loading && chat !is ChatUiState.Ready) return null
    val isPictureKnown = chat is ChatUiState.Ready && expression.isKnown
    return VisualNovelScene(
        characterId = characterId,
        pictureUrl = (expression.url ?: shownPortraitUrl).takeIf { isPictureKnown },
        portraitUrl = shownPortraitUrl.takeIf { isPictureKnown },
        tint = tint ?: NeutralTint,
        messages = look.messages,
        room = look.room
    )
}

/** The user's own picture behind the chat: null with the mode on, without one, and while something else than the chat shows. */
fun VisualNovelUiState.backgroundOf(chat: ChatUiState): ChatBackgroundScene? = when {
    settings?.isOn != false || background == null -> null
    chat is ChatUiState.Ready -> ChatBackgroundScene(background.pictureUri, background.brightness)
    chat is ChatUiState.Loading -> ChatBackgroundScene(pictureUri = null)
    else -> null
}

/**
 * What the page is asked for: null with the mode off and where it steps aside, as in [sceneOf]. It goes on while another screen
 * covers the chat, so the page doesn't change under it. [top]: where messages begin in Half screen, in Full screen at rest, and in
 * both while [isTyping], in dp. [tint]: `#rrggbb`.
 */
fun VisualNovelSettings.pageLook(isPicking: Boolean, isTallEnough: Boolean, top: Int, tint: String, isTyping: Boolean): PageVisualNovel? {
    if (!isOn || isPicking || !isTallEnough) return null
    return PageVisualNovel(
        immersion = messages == MessageLook.Immersion,
        full = room == TextRoom.FullScreen && !isTyping,
        top = top,
        tint = tint,
        typing = isTyping
    )
}

/** Tells the app shell ([onStageChange]) what this chat shows, and that it is gone. */
@Composable
fun ChatStageEffect(stage: ChatStage, onStageChange: (ChatStage?) -> Unit) {
    val change by rememberUpdatedState(onStageChange)
    SideEffect { change(stage) }
    DisposableEffect(Unit) { onDispose { change(null) } }
}

/** The sheet that explains the mode, and the way from it to a portrait. [isChatShown]: the chat has opened. */
@Composable
fun VisualNovelHost(
    state: VisualNovelUiState,
    viewModel: VisualNovelViewModel,
    isChatShown: Boolean,
    snackbarHostState: SnackbarHostState,
    onAddPictures: () -> Unit
) {
    val resources = LocalResources.current
    LifecycleResumeEffect(viewModel, isChatShown) {
        viewModel.onChatShown(isChatShown)
        onPauseOrDispose { viewModel.onChatShown(false) }
    }
    LaunchedEffect(viewModel) {
        viewModel.saveFailed.collect { snackbarHostState.showSnackbar(resources.getString(R.string.visual_novel_portrait_not_saved)) }
    }
    val pickers = rememberImagePickers(viewModel::onPicked)
    when (state.sheet) {
        VisualNovelSheet.Intro -> VisualNovelIntroSheet(
            name = state.name,
            hasPortrait = true,
            onAction = {
                viewModel.closeSheet()
                onAddPictures()
            },
            onDismiss = viewModel::closeSheet
        )
        VisualNovelSheet.IntroWithoutPortrait ->
            VisualNovelIntroSheet(name = state.name, hasPortrait = false, onAction = viewModel::choosePicture, onDismiss = viewModel::closeSheet)
        VisualNovelSheet.Sources -> PictureSheet(isWorking = false, onDismiss = viewModel::closeSheet) {
            PictureOptions(isWorking = state.isWaiting, onChoosePhoto = pickers::choosePhoto, onBrowseFiles = pickers::browseFiles)
        }
        null -> Unit
    }
    state.crop?.let {
        PhotoCropDialog(imageUri = it, frameAspect = CHARACTER_PICTURE_RATIO, onUse = viewModel::onCropped, onCancel = viewModel::cancelCrop)
    }
}
