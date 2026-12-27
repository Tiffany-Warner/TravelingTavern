package com.tiffles.travelingtavern.ui.chat.pictures

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.ui.chat.pictures.components.MakePictureActions
import com.tiffles.travelingtavern.ui.chat.pictures.components.MakePictureSheet
import com.tiffles.travelingtavern.ui.chat.showNotConnected
import kotlinx.coroutines.launch

/**
 * What pictures need from the Chat screen: the Picture sheet, short notices, and the words for a card in the chat.
 * [isChatReady]: the chat shows, so a picture can be asked for.
 */
@Composable
internal fun MakePictureHost(
    viewModel: MakePictureViewModel,
    isChatReady: Boolean,
    snackbarHostState: SnackbarHostState,
    chatFile: () -> String?,
    onSetUpSelfie: (chatFile: String, profileId: String) -> Unit,
    onSetUpPictures: () -> Unit,
    onOpenApiConnections: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MakePictureEffects(viewModel, snackbarHostState, onSetUpSelfie, onOpenApiConnections)
    if (!state.isOpen) return
    MakePictureSheet(
        state = state,
        isChatReady = isChatReady,
        actions = MakePictureActions(
            onKind = viewModel::pickKind,
            onDescription = viewModel::describe,
            onCharacterInIt = viewModel::setCharacterInIt,
            onProfile = viewModel::pickProfile,
            onMake = { chatFile()?.let(viewModel::make) },
            onSetUp = {
                viewModel.dismiss()
                onSetUpPictures()
            }
        ),
        onDismiss = viewModel::dismiss
    )
}

@Composable
private fun MakePictureEffects(
    viewModel: MakePictureViewModel,
    snackbarHostState: SnackbarHostState,
    onSetUpSelfie: (chatFile: String, profileId: String) -> Unit,
    onOpenApiConnections: () -> Unit
) {
    val setUpSelfie by rememberUpdatedState(onSetUpSelfie)
    val resources = LocalResources.current
    val openApiConnections by rememberUpdatedState(onOpenApiConnections)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            // Shown beside this collector, so the next event doesn't wait for a snackbar to go.
            launch {
                when (event) {
                    MakePictureEvent.Stopped -> snackbarHostState.showSnackbar(resources.getString(R.string.make_picture_stopped))
                    is MakePictureEvent.SetUpSelfie -> setUpSelfie(event.chatFile, event.profileId)
                    is MakePictureEvent.NotBegun ->
                        if (event.why != PictureStart.NotConnected) snackbarHostState.showSnackbar(resources.getString(event.why.textRes()))
                        else if (snackbarHostState.showNotConnected(resources) == SnackbarResult.ActionPerformed) openApiConnections()
                }
            }
        }
    }
    val undescribed by viewModel.undescribed.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(undescribed, resources) {
        undescribed?.let { viewModel.explain(it, it.failure.momentLines(resources)) }
    }
}
