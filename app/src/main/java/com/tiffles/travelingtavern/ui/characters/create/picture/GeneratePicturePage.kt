package com.tiffles.travelingtavern.ui.characters.create.picture

import android.content.res.Configuration
import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.pictures.OwnPicture
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureFailure
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.ui.characters.create.picture.components.MadePicture
import com.tiffles.travelingtavern.ui.characters.create.picture.components.MadePictureBar
import com.tiffles.travelingtavern.ui.characters.create.picture.components.MakeBar
import com.tiffles.travelingtavern.ui.characters.create.picture.components.MakingPicture
import com.tiffles.travelingtavern.ui.characters.create.picture.components.PictureFields
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlinx.coroutines.launch

/** The page's taps, grouped so previews and tests stay readable. */
data class GeneratePictureActions(
    val onBack: () -> Unit = {},
    val onShows: (String) -> Unit = {},
    val onStyle: (String) -> Unit = {},
    val onProfile: (id: String) -> Unit = {},
    val onWrite: () -> Unit = {},
    val onReplace: () -> Unit = {},
    val onStopWriting: () -> Unit = {},
    val onMake: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onShowPictures: () -> Unit = {},
    val onUse: () -> Unit = {},
    val onLeave: () -> Unit = {},
    val onCloseDialog: () -> Unit = {},
    val onOpenApiConnections: () -> Unit = {}
)

/** Generate a picture for the character [card], what the form holds now. [onUse]: a picture was taken, to be cropped. */
@Composable
fun GeneratePicturePage(viewModel: GeneratePictureViewModel, card: CharacterCard, onUse: (uri: String) -> Unit, onOpenApiConnections: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val currentOnUse by rememberUpdatedState(onUse)
    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            if (event is GeneratePictureEvent.Use) currentOnUse(event.uri)
            // Shown beside this collector, so the next event doesn't wait for a snackbar to go.
            event.text(resources)?.let { launch { snackbarHostState.showSnackbar(it) } }
        }
    }
    GeneratePictureContent(
        state = state,
        hasDescription = card.description.isNotBlank(),
        actions = GeneratePictureActions(
            onBack = viewModel::back,
            onShows = viewModel::setShows,
            onStyle = viewModel::setStyle,
            onProfile = viewModel::pickProfile,
            onWrite = { viewModel.write(card) },
            onReplace = { viewModel.replace(card) },
            onStopWriting = viewModel::stopWriting,
            onMake = viewModel::make,
            onStop = viewModel::stop,
            onPrevious = viewModel::previous,
            onNext = viewModel::next,
            onShowPictures = viewModel::showPictures,
            onUse = viewModel::use,
            onLeave = viewModel::leave,
            onCloseDialog = viewModel::closeDialog,
            onOpenApiConnections = onOpenApiConnections
        ),
        snackbarHostState = snackbarHostState
    )
}

private fun GeneratePictureEvent.text(resources: Resources): String? = when (this) {
    is GeneratePictureEvent.Use -> null
    GeneratePictureEvent.NotUsed -> resources.getString(R.string.own_picture_not_used)
    GeneratePictureEvent.Stopped -> resources.getString(R.string.make_picture_stopped)
}

/** The fields, the picture that is being made, or the one that was. [hasDescription]: the form has something to write a text from. */
@Composable
fun GeneratePictureContent(
    state: GeneratePictureUiState,
    hasDescription: Boolean,
    actions: GeneratePictureActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    val shown = state.shown
    VoicePage(
        title = stringResource(R.string.own_picture_title),
        onBack = actions.onBack,
        // A locked phone would end what is being made.
        modifier = if (state.canEdit) modifier else modifier.keepScreenOn(),
        bottomBar = {
            when {
                state.making != null -> Unit
                shown != null -> MadePictureBar(isTaking = state.isTaking, onUse = actions.onUse)
                else -> MakeBar(state, onMake = actions.onMake)
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) {
        when {
            state.making != null -> MakingPicture(state.making.isSlow, actions.onStop)
            shown != null -> MadePicture(state, shown, actions)
            else -> PictureFields(state, hasDescription, actions)
        }
    }
    GeneratePictureDialogs(state.dialog, actions)
}

@Composable
private fun GeneratePictureDialogs(dialog: GeneratePictureDialog?, actions: GeneratePictureActions) = when (dialog) {
    GeneratePictureDialog.ReplaceText -> ConfirmDialog(
        title = stringResource(R.string.looks_replace_title),
        message = stringResource(R.string.looks_replace_message),
        confirmLabel = stringResource(R.string.looks_replace),
        onConfirm = actions.onReplace,
        onDismiss = actions.onCloseDialog
    )
    GeneratePictureDialog.StopMaking -> ConfirmDialog(
        title = stringResource(R.string.own_picture_stop_title),
        message = stringResource(R.string.own_picture_stop_message),
        confirmLabel = stringResource(R.string.own_picture_stop),
        onConfirm = actions.onStop,
        onDismiss = actions.onCloseDialog,
        dismissLabel = stringResource(R.string.own_picture_keep_going)
    )
    GeneratePictureDialog.LeavePictures -> ConfirmDialog(
        title = stringResource(R.string.own_picture_leave_title),
        message = stringResource(R.string.own_picture_leave_message),
        confirmLabel = stringResource(R.string.own_picture_leave),
        onConfirm = actions.onLeave,
        onDismiss = actions.onCloseDialog,
        dismissLabel = stringResource(R.string.own_picture_keep_them)
    )
    null -> Unit
}

private val previewProfile = PictureProfile("a", "OpenRouter", PictureService.OpenRouter, PictureModel("a", "Gemini", takesPortrait = true))
private val previewState = GeneratePictureUiState(
    isOpen = true,
    shows = "A librarian with curly dark red hair in a messy bun and round glasses, leaning on a desk full of old books.",
    style = "Detailed digital painting",
    profiles = listOf(previewProfile),
    profile = previewProfile
)

@Composable
private fun GeneratePreview(state: GeneratePictureUiState) =
    TravelingTavernTheme { GeneratePictureContent(state, hasDescription = true, GeneratePictureActions()) }

@Preview(name = "Fields · light", showBackground = true)
@Preview(name = "Fields · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun GeneratePictureFieldsPreview() = GeneratePreview(previewState)

@Preview(name = "Failed, large font", showBackground = true, fontScale = 2f)
@Composable
private fun GeneratePictureFailedPreview() =
    GeneratePreview(previewState.copy(failure = OwnPictureFailure.Refused("This content isn't allowed.", isMute = false)))

@Preview(name = "Making", showBackground = true)
@Composable
private fun GeneratePictureMakingPreview() = GeneratePreview(previewState.copy(making = PictureInMaking("a")))

@Preview(name = "Three pictures", showBackground = true)
@Composable
private fun GeneratePictureMadePreview() =
    GeneratePreview(previewState.copy(pictures = List(3) { OwnPicture(ByteArray(0)) }, index = 1))
