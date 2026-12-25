package com.tiffles.travelingtavern.ui.chat.scene.prompts

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompt
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptKind
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Edit prompts in Chat's Scene sheet: what the app asks the model for, one row per prompt. */
@Composable
fun ScenePromptsScreen(
    onBack: () -> Unit,
    onOpenEditor: (ScenePromptKind) -> Unit,
    viewModel: ScenePromptsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.load() }
    ScenePromptsContent(uiState, onBack = onBack, onRetry = viewModel::load, onOpen = onOpenEditor)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScenePromptsContent(
    uiState: ScenePromptsUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (ScenePromptKind) -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.scene_prompts_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                ScenePromptsUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                ScenePromptsUiState.LoadFailed -> ScenePromptsLoadFailed(onRetry)
                is ScenePromptsUiState.Ready -> PromptRows(uiState.prompts, onOpen)
            }
        }
    }
}

/** The list and the editor say the same when nothing came in time. */
@Composable
internal fun ScenePromptsLoadFailed(onRetry: () -> Unit) {
    InlineBanner(
        modifier = Modifier.padding(16.dp),
        actions = { TextButton(onClick = onRetry) { Text(stringResource(R.string.mb_settings_retry)) } }
    ) { Text(stringResource(R.string.scene_prompts_load_failed), style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun PromptRows(prompts: List<ScenePrompt>, onOpen: (ScenePromptKind) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            stringResource(R.string.scene_prompts_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        prompts.forEach { prompt -> PromptRow(prompt, onClick = { onOpen(prompt.kind) }) }
    }
}

@Composable
private fun PromptRow(prompt: ScenePrompt, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(prompt.kind.nameRes()), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (prompt.isEdited) R.string.scene_prompts_edited else R.string.scene_prompts_original),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(name = "Scene prompts · light", showBackground = true)
@Preview(name = "Scene prompts · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ScenePromptsPreview() {
    TravelingTavernTheme { ScenePromptsContent(ScenePromptsUiState.Ready(previewScenePrompts()), {}, {}, {}) }
}

@Preview(name = "Scene prompts · load failed", showBackground = true)
@Composable
private fun ScenePromptsLoadFailedPreview() {
    TravelingTavernTheme { ScenePromptsContent(ScenePromptsUiState.LoadFailed, {}, {}, {}) }
}
