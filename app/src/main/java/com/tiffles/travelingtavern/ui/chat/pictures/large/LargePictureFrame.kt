package com.tiffles.travelingtavern.ui.chat.pictures.large

import android.content.res.Resources
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.chat.pictures.textRes
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import kotlinx.coroutines.flow.Flow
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

/** [isTaking]: the picture is being saved to the phone or copied. [asksToDelete]: the red dialog is open. */
data class LargePictureStatus(val isTaking: Boolean = false, val asksToDelete: Boolean = false, val isDeleting: Boolean = false)

/**
 * What every large view has around its [content]: the bar with Save, Copy and Delete, and the dialog that asks with [deleteMessage].
 * [barAction]: a button of the view's own, next to Save.
 */
@Composable
internal fun LargePictureFrame(
    status: LargePictureStatus,
    actions: LargePictureActions,
    deleteMessage: String,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    barAction: @Composable () -> Unit = {},
    content: @Composable () -> Unit
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { LargePictureBar(status.isTaking, actions, barAction) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) { content() }
    }
    if (status.asksToDelete) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.large_picture_delete_title),
            warning = null,
            message = deleteMessage,
            confirmLabel = stringResource(R.string.large_picture_delete),
            onConfirm = actions.onDelete,
            onDismiss = actions.onKeep,
            isWorking = status.isDeleting
        )
    }
}

/** Says what a large view reports, and leaves it once its last picture is gone. */
@Composable
internal fun LargePictureEffects(events: Flow<LargePictureEvent>, snackbarHostState: SnackbarHostState, onGone: () -> Unit = {}) {
    val resources = LocalResources.current
    val gone by rememberUpdatedState(onGone)
    LaunchedEffect(events) {
        events.collect { event ->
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
    LargePictureEvent.FileNotDeleted -> resources.getString(R.string.gallery_not_deleted)
    LargePictureEvent.Gone -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LargePictureBar(isTaking: Boolean, actions: LargePictureActions, barAction: @Composable () -> Unit) {
    var isMenuOpen by remember { mutableStateOf(false) }
    TopAppBar(
        title = {},
        navigationIcon = {
            IconButton(onClick = actions.onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
            }
        },
        actions = {
            IconButton(onClick = actions.onSave, enabled = !isTaking) {
                Icon(painterResource(R.drawable.ic_download), contentDescription = stringResource(R.string.large_picture_save))
            }
            barAction()
            IconButton(onClick = { isMenuOpen = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.chat_more))
            }
            DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.large_picture_copy)) },
                    enabled = !isTaking,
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
