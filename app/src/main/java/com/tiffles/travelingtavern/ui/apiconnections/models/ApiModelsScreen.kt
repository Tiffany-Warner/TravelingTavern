package com.tiffles.travelingtavern.ui.apiconnections.models

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiModel
import com.tiffles.travelingtavern.ui.components.AppBarSearchField
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The model list (1.11), opened from API connections' Model row. Full-screen: no bottom bar. */
@Composable
fun ApiModelsScreen(onClose: () -> Unit, viewModel: ApiModelsViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ApiModelsEvent.Close -> onClose()
            }
        }
    }
    ApiModelsContent(
        uiState = uiState,
        onBack = onClose,
        onQueryChange = viewModel::setQuery,
        onPick = viewModel::pick,
        onRetry = viewModel::retry
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiModelsContent(
    uiState: ApiModelsUiState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onPick: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    if (uiState is ApiModelsUiState.Content) {
                        AppBarSearchField(
                            query = uiState.query,
                            onQueryChange = onQueryChange,
                            placeholder = stringResource(R.string.api_models_search)
                        )
                    } else {
                        Text(stringResource(R.string.api_models_title))
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        }
    ) { innerPadding ->
        val inner = Modifier.padding(innerPadding).imePadding()
        when (uiState) {
            ApiModelsUiState.Loading -> Box(inner.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            ApiModelsUiState.LoadFailed -> LoadFailed(onRetry, inner)
            is ApiModelsUiState.Content -> ModelList(uiState, onPick, inner)
        }
    }
}

@Composable
private fun LoadFailed(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.api_models_failed), style = MaterialTheme.typography.bodyLarge)
        TextButton(onClick = onRetry) { Text(stringResource(R.string.webview_retry)) }
    }
}

@Composable
private fun ModelList(content: ApiModelsUiState.Content, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        if (content.saving) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        if (content.pickFailed) {
            Text(
                text = stringResource(R.string.api_model_set_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(16.dp)
            )
        }
        if (content.models.isEmpty()) {
            Text(
                text = stringResource(R.string.api_models_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(content.models, key = { it.id }) { model ->
                ModelRow(model, selected = model.id == content.selectedId, enabled = content.canPick, onPick = onPick)
            }
        }
    }
}

/** One model: its name, its id under it when they differ, a check on SillyTavern's current one. */
@Composable
private fun ModelRow(model: ApiModel, selected: Boolean, enabled: Boolean, onPick: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, role = Role.Button) { onPick(model.id) }
            .semantics { this.selected = selected }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(model.name, style = MaterialTheme.typography.bodyLarge)
            if (model.name != model.id) {
                Text(model.id, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

private val previewModels = listOf(
    ApiModel("mock-model", "mock-model"),
    ApiModel("vendor/model-a", "Vendor: Model A"),
    ApiModel("vendor/model-b", "Vendor: Model B")
)

@Preview(name = "List · light", showBackground = true)
@Preview(name = "List · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ApiModelsListPreview() {
    TravelingTavernTheme {
        ApiModelsContent(ApiModelsUiState.Content(previewModels, selectedId = "vendor/model-a"), {}, {}, {}, {})
    }
}

@Preview(name = "Load failed", showBackground = true)
@Composable
private fun ApiModelsFailedPreview() {
    TravelingTavernTheme { ApiModelsContent(ApiModelsUiState.LoadFailed, {}, {}, {}, {}) }
}
