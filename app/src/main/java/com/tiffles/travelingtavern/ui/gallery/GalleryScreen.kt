package com.tiffles.travelingtavern.ui.gallery

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.pictures.GalleryPicture
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureActions
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureEffects
import com.tiffles.travelingtavern.ui.components.ConnectingBanner
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.components.PicturesProblem
import com.tiffles.travelingtavern.ui.components.PicturesProblemBanner
import com.tiffles.travelingtavern.ui.gallery.components.GalleryGrid
import com.tiffles.travelingtavern.ui.gallery.components.GalleryPager
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The gallery's taps, grouped so previews and tests stay readable. */
data class GalleryActions(
    val onBack: () -> Unit = {},
    val onOpen: (GalleryPicture) -> Unit = {},
    val onMakePicture: () -> Unit = {},
    val onOpenPictureSettings: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onOpenServerSettings: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {}
)

/** All pictures of one character; a tap shows one large, in the same place. */
@Composable
fun GalleryScreen(
    onBack: () -> Unit,
    onMakePicture: () -> Unit,
    onOpenPictureSettings: (characterId: String) -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: GalleryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    LifecycleStartEffect(viewModel) {
        viewModel.onShown()
        onStopOrDispose { viewModel.onHidden() }
    }
    LargePictureEffects(viewModel.events, snackbarHostState)
    GalleryContent(
        state = state,
        actions = GalleryActions(
            onBack = onBack,
            onOpen = viewModel::open,
            onMakePicture = onMakePicture,
            onOpenPictureSettings = { onOpenPictureSettings(viewModel.characterId) },
            onRetry = viewModel::retry,
            onOpenServerSettings = onOpenServerSettings,
            onOpenFullSillyTavern = onOpenFullSillyTavern
        ),
        largeActions = LargePictureActions(
            onBack = viewModel::close,
            onSave = viewModel::save,
            onCopy = viewModel::copy,
            onAskToDelete = viewModel::askToDelete,
            onDelete = viewModel::delete,
            onKeep = viewModel::keep
        ),
        snackbarHostState = snackbarHostState
    )
}

@Composable
fun GalleryContent(
    state: GalleryUiState,
    actions: GalleryActions,
    largeActions: LargePictureActions,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    val grid = rememberLazyGridState()
    // The one that was large last: the page shows it again.
    var lastSeen by rememberSaveable { mutableStateOf<String?>(null) }
    val open = state.open
    if (open == null) {
        GalleryPage(state, actions, grid, lastSeen, onSeen = { lastSeen = null }, snackbarHostState)
    } else {
        val close = {
            lastSeen = open.file
            largeActions.onBack()
        }
        BackHandler(onBack = close)
        GalleryPager(state.pictures.orEmpty(), open, state.large, largeActions.copy(onBack = close), onShown = actions.onOpen, snackbarHostState)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GalleryPage(
    state: GalleryUiState,
    actions: GalleryActions,
    grid: LazyGridState,
    lastSeen: String?,
    onSeen: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { GalleryTopBar(state, actions) },
        bottomBar = { if (state.showsMakePicture) MakePictureBar(actions.onMakePicture) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            ProblemBanner(state, actions)
            val pictures = state.pictures
            when {
                !pictures.isNullOrEmpty() -> GalleryGrid(pictures, state.reads, actions.onOpen, grid, lastSeen, onSeen)
                state.problem == PicturesProblem.NotLoaded ->
                    EmptyState(stringResource(R.string.gallery_failed), stringResource(R.string.webview_retry), actions.onRetry)
                state.problem != null || (state.isConnecting && pictures != null) -> Unit
                pictures == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else -> NoPictures(state.name)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GalleryTopBar(state: GalleryUiState, actions: GalleryActions) = TopAppBar(
    title = {
        Text(
            if (state.name.isEmpty()) stringResource(R.string.gallery_title) else stringResource(R.string.gallery_title_of, state.name),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() }
        )
    },
    navigationIcon = {
        IconButton(onClick = actions.onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
        }
    },
    actions = {
        if (state.hasPictureSettings) {
            IconButton(onClick = actions.onOpenPictureSettings) {
                Icon(painterResource(R.drawable.ic_tune), contentDescription = stringResource(R.string.character_picture_settings))
            }
        }
    }
)

@Composable
private fun MakePictureBar(onMake: () -> Unit) = FormBottomBar {
    Button(onClick = onMake, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.gallery_make))
    }
}

/** What went wrong, above the pictures that were read before; without any, an error of SillyTavern's shows in their place. */
@Composable
private fun ProblemBanner(state: GalleryUiState, actions: GalleryActions) {
    val modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp)
    // Without pictures, the progress circle shows.
    if (state.isConnecting && state.pictures != null) return ConnectingBanner(modifier)
    val problem = state.problem ?: return
    if (problem == PicturesProblem.NotLoaded && state.pictures.isNullOrEmpty()) return
    PicturesProblemBanner(
        problem = problem,
        failed = stringResource(R.string.gallery_failed),
        onRetry = actions.onRetry,
        onOpenServerSettings = actions.onOpenServerSettings,
        onOpenFullSillyTavern = actions.onOpenFullSillyTavern,
        modifier = modifier
    )
}

@Composable
private fun NoPictures(name: String) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.gallery_empty, name),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

private val previewPictures = List(8) { GalleryPicture("$it", "$it", "") }

@Preview(name = "Pictures · light", showBackground = true)
@Preview(name = "Pictures · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun GalleryPreview() = TravelingTavernTheme {
    GalleryContent(GalleryUiState("Ivy", previewPictures, canMakePicture = true, hasPictureSettings = true), GalleryActions(), LargePictureActions())
}

@Preview(name = "Empty", showBackground = true)
@Composable
private fun GalleryEmptyPreview() = TravelingTavernTheme {
    GalleryContent(GalleryUiState("Ivy", emptyList(), canMakePicture = true), GalleryActions(), LargePictureActions())
}

@Preview(name = "Not connected", showBackground = true)
@Composable
private fun GalleryOfflinePreview() = TravelingTavernTheme {
    GalleryContent(
        GalleryUiState("Ivy", previewPictures, problem = PicturesProblem.NotConnected(PageError.Unreachable)), GalleryActions(), LargePictureActions()
    )
}

@Preview(name = "Failed", showBackground = true)
@Composable
private fun GalleryFailedPreview() = TravelingTavernTheme {
    GalleryContent(GalleryUiState("Ivy", problem = PicturesProblem.NotLoaded), GalleryActions(), LargePictureActions())
}
