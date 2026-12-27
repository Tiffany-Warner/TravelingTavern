package com.tiffles.travelingtavern.ui.chat.pictures.large

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.OpenPicture
import com.tiffles.travelingtavern.domain.model.pictures.PictureToChange
import com.tiffles.travelingtavern.domain.model.pictures.ShownPicture
import com.tiffles.travelingtavern.ui.chat.pictures.change.ChangePictureHost
import com.tiffles.travelingtavern.ui.chat.pictures.change.ChangePictureViewModel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** A picture of the chat, large. Both view models are the chat's own, whose taps opened it. */
@Composable
fun LargePictureScreen(onBack: () -> Unit, viewModel: LargePictureViewModel, change: ChangePictureViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val close by rememberUpdatedState(onBack)
    LargePictureEffects(viewModel.events, snackbarHostState, onGone = onBack)
    LaunchedEffect(change) { change.begun.collect { close() } }
    val shown = state
    if (shown == null) {
        LaunchedEffect(Unit) { close() }
        return
    }
    LargePictureContent(
        state = shown,
        actions = LargePictureActions(
            onBack = onBack,
            onPrevious = viewModel::previous,
            onNext = viewModel::next,
            onSave = viewModel::save,
            onCopy = viewModel::copy,
            onToggleHidden = viewModel::toggleHidden,
            onChange = { change.open(shown.picture.toChange()) },
            onAskToDelete = viewModel::askToDelete,
            onDelete = viewModel::delete,
            onKeep = viewModel::keep
        ),
        snackbarHostState = snackbarHostState
    )
    ChangePictureHost(change)
}

private fun OpenPicture.toChange() = PictureToChange.InMessage(chat, sendDate, name, shown.shows)

@Composable
fun LargePictureContent(
    state: LargePictureUiState,
    actions: LargePictureActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    val picture = state.picture
    LargePictureFrame(
        status = LargePictureStatus(state.isTaking, state.asksToDelete, state.isDeleting),
        actions = actions,
        deleteMessage = stringResource(R.string.large_picture_delete_message),
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        barAction = { HideFromAiButton(picture.isHidden, enabled = !state.isHiding, onClick = actions.onToggleHidden) }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val screenHeight = maxHeight
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                ZoomablePicture(
                    url = picture.shown.url,
                    description = stringResource(R.string.large_picture_from, picture.name, picture.shown.shows),
                    maxHeight = screenHeight
                ) {
                    if (picture.pictures.size > 1) {
                        PictureArrows(picture.index, picture.pictures.size, actions.onPrevious, actions.onNext, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
                    }
                }
                WhatItShows(picture.shown.shows, picture.isHidden, actions.onChange)
            }
        }
    }
}

@Composable
private fun WhatItShows(text: String, isHidden: Boolean, onChange: () -> Unit) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.large_picture_shows),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() }
        )
        Text(text, style = MaterialTheme.typography.bodyLarge)
        WhoReadsIt(isHidden)
        ChangeButton(onChange)
    }
}

@Composable
private fun ChangeButton(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)
    ) {
        Icon(painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
        Text(stringResource(R.string.large_picture_change))
    }
}

private val previewState = LargePictureUiState(
    OpenPicture(
        chat = ChatRef("Ivy.png", "Ivy - 1"),
        sendDate = "",
        name = "Ivy",
        index = 1,
        pictures = List(3) { ShownPicture("$it", "", "Dark green raincoat with the hood down, on a rainy city street at night.") },
        messageId = 4,
        isHidden = false
    )
)

@Preview(name = "Large picture · light", showBackground = true)
@Preview(name = "Large picture · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LargePicturePreview() = TravelingTavernTheme { LargePictureContent(previewState, LargePictureActions()) }
