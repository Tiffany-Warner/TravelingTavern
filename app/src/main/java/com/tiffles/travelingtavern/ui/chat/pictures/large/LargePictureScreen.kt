package com.tiffles.travelingtavern.ui.chat.pictures.large

import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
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
import com.tiffles.travelingtavern.ui.chat.pictures.textRes
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlinx.coroutines.launch

/** The large view's taps, grouped so previews and tests stay readable. */
data class LargePictureActions(
    val onBack: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onCopy: () -> Unit = {},
    val onToggleHidden: () -> Unit = {},
    val onChange: () -> Unit = {},
    val onAskToDelete: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onKeep: () -> Unit = {}
)

/** A picture of the chat, large. Both view models are the chat's own, whose taps opened it. */
@Composable
fun LargePictureScreen(onBack: () -> Unit, viewModel: LargePictureViewModel, change: ChangePictureViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val close by rememberUpdatedState(onBack)
    LargePictureEffects(viewModel, snackbarHostState, onGone = onBack)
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
private fun LargePictureEffects(viewModel: LargePictureViewModel, snackbarHostState: SnackbarHostState, onGone: () -> Unit) {
    val resources = LocalResources.current
    val gone by rememberUpdatedState(onGone)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            if (event == LargePictureEvent.Gone) gone()
            // Shown beside this collector, so the next event doesn't wait for a snackbar to go.
            event.text(resources)?.let { launch { snackbarHostState.showSnackbar(it) } }
        }
    }
}

private fun LargePictureEvent.text(resources: Resources): String? = when (this) {
    LargePictureEvent.Saved -> resources.getString(R.string.large_picture_saved)
    LargePictureEvent.NotSaved -> resources.getString(R.string.large_picture_not_saved)
    // Android 13 and later show what was copied themselves.
    LargePictureEvent.Copied -> if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) resources.getString(R.string.large_picture_copied) else null
    LargePictureEvent.NotCopied -> resources.getString(R.string.large_picture_not_copied)
    is LargePictureEvent.NotDeleted -> resources.getString(why.textRes())
    is LargePictureEvent.NotHidden -> resources.getString(why.textRes())
    LargePictureEvent.Gone -> null
}

@Composable
fun LargePictureContent(
    state: LargePictureUiState,
    actions: LargePictureActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    val picture = state.picture
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { LargePictureBar(state, actions) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        BoxWithConstraints(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            val screenHeight = maxHeight
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                ZoomablePicture(picture, maxHeight = screenHeight, onPrevious = actions.onPrevious, onNext = actions.onNext)
                WhatItShows(picture.shown.shows, picture.isHidden, actions.onChange)
            }
        }
    }
    if (state.asksToDelete) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.large_picture_delete_title),
            warning = null,
            message = stringResource(R.string.large_picture_delete_message),
            confirmLabel = stringResource(R.string.large_picture_delete),
            onConfirm = actions.onDelete,
            onDismiss = actions.onKeep,
            isWorking = state.isDeleting
        )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LargePictureBar(state: LargePictureUiState, actions: LargePictureActions) {
    var isMenuOpen by remember { mutableStateOf(false) }
    TopAppBar(
        title = {},
        navigationIcon = {
            IconButton(onClick = actions.onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
            }
        },
        actions = {
            IconButton(onClick = actions.onSave, enabled = !state.isTaking) {
                Icon(painterResource(R.drawable.ic_download), contentDescription = stringResource(R.string.large_picture_save))
            }
            HideFromAiButton(state.picture.isHidden, enabled = !state.isHiding, onClick = actions.onToggleHidden)
            IconButton(onClick = { isMenuOpen = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.chat_more))
            }
            DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.large_picture_copy)) },
                    enabled = !state.isTaking,
                    onClick = {
                        isMenuOpen = false
                        actions.onCopy()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.large_picture_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        isMenuOpen = false
                        actions.onAskToDelete()
                    }
                )
            }
        }
    )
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
