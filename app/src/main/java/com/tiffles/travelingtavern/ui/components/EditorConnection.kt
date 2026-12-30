package com.tiffles.travelingtavern.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** An editor ([content]) with the connection banner above it while SillyTavern's page couldn't be loaded, so nobody has to leave their text to load it again. */
@Composable
fun EditorConnection(
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: EditorConnectionViewModel = hiltViewModel(),
    content: @Composable () -> Unit
) {
    val error by viewModel.error.collectAsStateWithLifecycle()
    EditorConnectionContent(error, viewModel::retry, onOpenServerSettings, onOpenFullSillyTavern, content)
}

@Composable
fun EditorConnectionContent(
    error: PageError?,
    onRetry: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    content: @Composable () -> Unit
) {
    val topInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
    Column(modifier = Modifier.fillMaxSize()) {
        if (error != null) {
            ConnectionBanner(
                error = error,
                onRetry = onRetry,
                onOpenServerSettings = onOpenServerSettings,
                onOpenFullSillyTavern = onOpenFullSillyTavern,
                modifier = Modifier.windowInsetsPadding(topInsets).padding(start = 16.dp, top = 8.dp, end = 16.dp)
            )
        }
        // The banner already pads for the status bar; the editor below mustn't count it again.
        Box(modifier = Modifier.weight(1f).then(if (error != null) Modifier.consumeWindowInsets(topInsets) else Modifier)) { content() }
    }
}

@Preview(showBackground = true, heightDp = 200)
@Composable
private fun EditorConnectionPreview() {
    TravelingTavernTheme {
        EditorConnectionContent(PageError.Unreachable, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {}) {
            Text("The editor", modifier = Modifier.padding(16.dp))
        }
    }
}
