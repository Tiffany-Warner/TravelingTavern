package com.tiffles.travelingtavern.ui.fullsillytavern

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import com.tiffles.travelingtavern.ui.components.StuckPageBanner
import com.tiffles.travelingtavern.ui.navigation.ChatChromeHeight
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Full SillyTavern: SillyTavern's full UI, unstyled. Only the top bar (and on the first visit, a
 * banner) is drawn here; below it the app shell reveals the shared WebView with clean mode off.
 * Back (the arrow or the system gesture) always leaves, also while the parked scrim covers the
 * app, which hands Back to the app (no lockout).
 */
@Composable
fun FullSillyTavernScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FullSillyTavernViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    FullSillyTavernContent(
        uiState = uiState,
        onBack = onBack,
        onDismissBanner = viewModel::dismissBanner,
        onRefreshStuckPage = viewModel::refreshStuckPage,
        onDismissFileNotSaved = viewModel::dismissFileNotSaved,
        modifier = modifier
    )
}

/** Stateless: an opaque top bar and the optional banners; everything below them is see-through. */
@Composable
fun FullSillyTavernContent(
    uiState: FullSillyTavernUiState,
    onBack: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier,
    onRefreshStuckPage: () -> Unit = {},
    onDismissFileNotSaved: () -> Unit = {}
) {
    Column(modifier = modifier.fillMaxSize()) {
        FullSillyTavernTopBar(onBack = onBack)
        uiState.stuckPage?.let {
            StuckPageBanner(it, onRefresh = onRefreshStuckPage, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        if (uiState.isFileNotSaved) {
            FullSillyTavernBanner(
                text = stringResource(R.string.full_sillytavern_file_not_saved),
                onDismiss = onDismissFileNotSaved,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        if (uiState.showBanner) {
            FullSillyTavernBanner(
                text = stringResource(R.string.full_sillytavern_banner),
                onDismiss = onDismissBanner,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

/** The same height as Chat's top bar, so the page below it keeps its top edge. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullSillyTavernTopBar(onBack: () -> Unit) {
    TopAppBar(
        expandedHeight = ChatChromeHeight,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.full_sillytavern_back))
            }
        },
        title = { Text(stringResource(R.string.full_sillytavern_title)) }
    )
}

/** On the first visit, and when a file wasn't saved; it covers the top of the page until dismissed or full SillyTavern is left. */
@Composable
private fun FullSillyTavernBanner(text: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp)
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.full_sillytavern_banner_dismiss))
            }
        }
    }
}

@Preview(name = "First visit", showBackground = true)
@Preview(name = "First visit · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FullSillyTavernFirstVisitPreview() {
    TravelingTavernTheme {
        FullSillyTavernContent(uiState = FullSillyTavernUiState(showBanner = true), onBack = {}, onDismissBanner = {})
    }
}

@Preview(name = "File not saved", showBackground = true)
@Composable
private fun FullSillyTavernFileNotSavedPreview() {
    TravelingTavernTheme {
        FullSillyTavernContent(uiState = FullSillyTavernUiState(isFileNotSaved = true), onBack = {}, onDismissBanner = {})
    }
}

@Preview(name = "Stuck saving a reply", showBackground = true)
@Composable
private fun FullSillyTavernStuckPreview() {
    TravelingTavernTheme {
        FullSillyTavernContent(uiState = FullSillyTavernUiState(stuckPage = StuckPage.ReplySave), onBack = {}, onDismissBanner = {})
    }
}

@Preview(name = "Later visits", showBackground = true)
@Composable
private fun FullSillyTavernPreview() {
    TravelingTavernTheme {
        FullSillyTavernContent(uiState = FullSillyTavernUiState(), onBack = {}, onDismissBanner = {})
    }
}
