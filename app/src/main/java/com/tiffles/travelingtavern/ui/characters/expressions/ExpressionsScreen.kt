package com.tiffles.travelingtavern.ui.characters.expressions

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.ui.characters.expressions.components.AsksAiCard
import com.tiffles.travelingtavern.ui.characters.expressions.components.EXPRESSION_RATIO
import com.tiffles.travelingtavern.ui.characters.expressions.components.EmotionPreparationCard
import com.tiffles.travelingtavern.ui.characters.expressions.components.ExpressionGrid
import com.tiffles.travelingtavern.ui.characters.expressions.components.ExpressionSheetActions
import com.tiffles.travelingtavern.ui.characters.expressions.components.ExpressionSheets
import com.tiffles.travelingtavern.ui.components.ConnectingBanner
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.PhotoCropDialog
import com.tiffles.travelingtavern.ui.components.PicturesProblem
import com.tiffles.travelingtavern.ui.components.PicturesProblemBanner
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.components.outlinedButtonColors
import com.tiffles.travelingtavern.ui.components.rememberFilePicker
import com.tiffles.travelingtavern.ui.components.rememberImagePickers
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The page's taps, grouped so previews and tests stay readable. */
data class ExpressionsActions(
    val onBack: () -> Unit = {},
    val onOpen: (Emotion) -> Unit = {},
    val onChooseZip: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onKeep: () -> Unit = {},
    val onCropped: (PhotoCrop) -> Unit = {},
    val onCancelCrop: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onPrepareAgain: () -> Unit = {},
    val onOpenServerSettings: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {}
)

/** One character's pictures for each emotion. They are SillyTavern's own. */
@Composable
fun ExpressionsScreen(
    onBack: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: ExpressionsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val images = rememberImagePickers(viewModel::onPicked)
    val chooseZip = rememberFilePicker(viewModel::onZipPicked)
    LifecycleStartEffect(viewModel) {
        viewModel.onShown()
        onStopOrDispose { viewModel.onHidden() }
    }
    ExpressionNotices(viewModel, snackbarHostState)
    ExpressionsContent(
        state = state,
        actions = ExpressionsActions(
            onBack = onBack,
            onOpen = viewModel::open,
            onChooseZip = chooseZip,
            onRemove = viewModel::remove,
            onKeep = viewModel::keep,
            onCropped = viewModel::onCropped,
            onCancelCrop = viewModel::cancelCrop,
            onRetry = viewModel::retry,
            onPrepareAgain = viewModel::prepareAgain,
            onOpenServerSettings = onOpenServerSettings,
            onOpenFullSillyTavern = onOpenFullSillyTavern
        ),
        sheetActions = ExpressionSheetActions(
            onDismiss = viewModel::closeSheet,
            onChoosePhoto = images::choosePhoto,
            onBrowseFiles = images::browseFiles,
            onLargeShown = viewModel::onLargeShown,
            onChange = viewModel::change,
            onRemove = viewModel::askToRemove,
            onChooseZip = chooseZip,
            onAddZip = viewModel::addZip,
            onStopZip = viewModel::stopZip
        ),
        snackbarHostState = snackbarHostState
    )
}

@Composable
private fun ExpressionNotices(viewModel: ExpressionsViewModel, snackbarHostState: SnackbarHostState) {
    val resources = LocalResources.current
    LaunchedEffect(viewModel, resources) {
        viewModel.events.collect { event ->
            val text = when (event) {
                ExpressionEvent.NotAdded -> R.string.expressions_not_added
                ExpressionEvent.NotRemoved -> R.string.expressions_not_removed
                ExpressionEvent.TooLarge -> R.string.expressions_too_large
            }
            snackbarHostState.showSnackbar(resources.getString(text))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressionsContent(
    state: ExpressionsUiState,
    actions: ExpressionsActions,
    sheetActions: ExpressionSheetActions,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    var showsInfo by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.expressions_title), modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                },
                actions = {
                    IconButton(onClick = { showsInfo = true }) {
                        Icon(painterResource(R.drawable.ic_info), contentDescription = stringResource(R.string.expressions_info))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            ProblemBanner(state, actions)
            val pictures = state.pictures
            when {
                pictures != null -> ExpressionGrid(pictures, state.reads, state.adding, enabled = !state.isChanging, onOpen = actions.onOpen) {
                    Header(state, pictures.size, actions)
                }
                state.problem == PicturesProblem.NotLoaded ->
                    EmptyState(stringResource(R.string.expressions_failed), stringResource(R.string.webview_retry), actions.onRetry)
                state.problem == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
    ExpressionSheets(state, sheetActions)
    ExpressionDialogs(state, actions)
    if (showsInfo) Info(onDismiss = { showsInfo = false })
}

/** Above the pictures that were read before; without any, an error of SillyTavern's shows in their place. */
@Composable
private fun ProblemBanner(state: ExpressionsUiState, actions: ExpressionsActions) {
    val modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp)
    // Without pictures, the progress circle shows.
    if (state.isConnecting && state.pictures != null) return ConnectingBanner(modifier)
    val problem = state.problem ?: return
    if (problem == PicturesProblem.NotLoaded && state.pictures == null) return
    PicturesProblemBanner(
        problem = problem,
        failed = stringResource(R.string.expressions_failed),
        onRetry = actions.onRetry,
        onOpenServerSettings = actions.onOpenServerSettings,
        onOpenFullSillyTavern = actions.onOpenFullSillyTavern,
        modifier = modifier
    )
}

@Composable
private fun Header(state: ExpressionsUiState, count: Int, actions: ExpressionsActions) {
    val name = state.name
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // The name can arrive after the pictures.
        if (name.isNotEmpty()) Text(
            when (count) {
                0 -> stringResource(R.string.expressions_none, name)
                Emotion.entries.size -> stringResource(R.string.expressions_all)
                else -> stringResource(R.string.expressions_some, count, name)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.preparation?.let { EmotionPreparationCard(it, onTryAgain = actions.onPrepareAgain) }
        if (state.asksAi) AsksAiCard(onOpenFullSillyTavern = actions.onOpenFullSillyTavern)
        OutlinedButton(
            colors = outlinedButtonColors(),
            onClick = actions.onChooseZip,
            enabled = !state.isChanging,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text(stringResource(R.string.expressions_add_zip), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun ExpressionDialogs(state: ExpressionsUiState, actions: ExpressionsActions) {
    if (state.removal != null) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.expressions_remove_title),
            warning = null,
            message = stringResource(R.string.expressions_remove_message),
            confirmLabel = stringResource(R.string.expressions_remove_action),
            onConfirm = actions.onRemove,
            onDismiss = actions.onKeep,
            isWorking = state.removal.isWorking
        )
    }
    if (state.crop != null) {
        PhotoCropDialog(imageUri = state.crop, frameAspect = EXPRESSION_RATIO, onUse = actions.onCropped, onCancel = actions.onCancelCrop)
    }
}

@Composable
private fun Info(onDismiss: () -> Unit) = InfoSheet(
    title = stringResource(R.string.expressions_title),
    paragraphs = listOf(
        AnnotatedString(stringResource(R.string.expressions_info_how)),
        AnnotatedString(stringResource(R.string.expressions_info_zip))
    ),
    onDismiss = onDismiss
)

private val previewPictures = listOf(Emotion.Admiration, Emotion.Joy).associateWith { ExpressionPicture("", emptyList()) }

@Preview(name = "Some · light", showBackground = true)
@Preview(name = "Some · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ExpressionsPreview() = TravelingTavernTheme {
    ExpressionsContent(ExpressionsUiState("Ivy", previewPictures), ExpressionsActions(), ExpressionSheetActions())
}

@Preview(name = "None", showBackground = true)
@Composable
private fun ExpressionsNonePreview() = TravelingTavernTheme {
    ExpressionsContent(ExpressionsUiState("Ivy", emptyMap()), ExpressionsActions(), ExpressionSheetActions())
}

@Preview(name = "Not connected", showBackground = true)
@Composable
private fun ExpressionsOfflinePreview() = TravelingTavernTheme {
    ExpressionsContent(
        ExpressionsUiState("Ivy", previewPictures, problem = PicturesProblem.NotConnected(PageError.Unreachable)),
        ExpressionsActions(),
        ExpressionSheetActions()
    )
}

@Preview(name = "Failed", showBackground = true)
@Composable
private fun ExpressionsFailedPreview() = TravelingTavernTheme {
    ExpressionsContent(ExpressionsUiState("Ivy", problem = PicturesProblem.NotLoaded), ExpressionsActions(), ExpressionSheetActions())
}
