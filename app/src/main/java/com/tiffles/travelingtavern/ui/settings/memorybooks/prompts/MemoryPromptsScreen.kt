package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPromptList
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import java.time.Instant
import com.tiffles.travelingtavern.ui.components.BannerTone
import com.tiffles.travelingtavern.ui.components.ConnectionBanner
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.settings.memorybooks.previewSetup
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.PromptConfirmDialog
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.PromptResetBanner
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.PromptRow
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.StartFromSheet
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.UsePromptSheet
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.promptReloadLine
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The prompt list's taps, grouped so previews and tests stay readable. */
data class PromptsActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRetryPage: () -> Unit = {},
    val onOpenServerSettings: () -> Unit = {},
    val onOpen: (MemoryPrompt) -> Unit = {},
    val onAction: (MemoryPrompt, PromptAction) -> Unit = { _, _ -> },
    val onNew: () -> Unit = {},
    val onStartFrom: (MemoryPrompt) -> Unit = {},
    val onUseIn: (MemoryPrompt, MemoryBooksProfile) -> Unit = { _, _ -> },
    val onCloseSheet: () -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onCancelConfirm: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onConfirmRestore: () -> Unit = {},
    val onCancelRestore: () -> Unit = {},
    val onDismissReset: () -> Unit = {}
)

/** Settings → Memory Books → Memory prompts. Opening one, New prompt and Duplicate open the prompt editor. */
@Composable
fun MemoryPromptsScreen(
    onBack: () -> Unit,
    onOpenEditor: (key: String, isNew: Boolean) -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    onOpenServerSettings: () -> Unit,
    viewModel: MemoryPromptsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val reload by viewModel.reload.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val failed = stringResource(R.string.mb_prompts_action_failed)
    val newName = stringResource(R.string.mb_prompts_new_name)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is PromptsEvent.OpenNew -> onOpenEditor(event.key, true)
                PromptsEvent.Failed -> snackbar.showSnackbar(failed)
            }
        }
    }
    MemoryPromptsContent(
        uiState = uiState,
        reload = reload,
        actions = PromptsActions(
            onBack = onBack,
            onRetry = viewModel::retry,
            onRetryPage = viewModel::retryPage,
            onOpenServerSettings = onOpenServerSettings,
            onOpen = { onOpenEditor(it.key, false) },
            onAction = viewModel::onAction,
            onNew = viewModel::openStartFrom,
            onStartFrom = { viewModel.startFrom(it, newName) },
            onUseIn = viewModel::useIn,
            onCloseSheet = viewModel::closeSheet,
            onConfirm = viewModel::confirm,
            onCancelConfirm = viewModel::cancelConfirm,
            onOpenFullSillyTavern = onOpenFullSillyTavern,
            onRestore = viewModel::askRestore,
            onConfirmRestore = viewModel::restore,
            onCancelRestore = viewModel::cancelRestore,
            onDismissReset = viewModel::dismissReset
        ),
        snackbar = snackbar
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryPromptsContent(
    uiState: PromptsUiState,
    actions: PromptsActions,
    modifier: Modifier = Modifier,
    reload: PromptReload = PromptReload.Idle,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val ready = uiState as? PromptsUiState.Ready
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.mb_prompts_title))
                        Text(
                            stringResource(R.string.mb_prompts_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        bottomBar = { ready?.let { BottomBar(it, reload, actions.onNew) } },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                PromptsUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                is PromptsUiState.ServerError -> ConnectionBanner(
                    error = uiState.error,
                    onRetry = actions.onRetryPage,
                    onOpenServerSettings = actions.onOpenServerSettings,
                    onOpenFullSillyTavern = actions.onOpenFullSillyTavern,
                    modifier = Modifier.padding(16.dp)
                )
                PromptsUiState.LoadFailed -> InlineBanner(
                    modifier = Modifier.padding(16.dp),
                    actions = { TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.mb_settings_retry)) } }
                ) { Text(stringResource(R.string.mb_prompts_load_failed), style = MaterialTheme.typography.bodyMedium) }
                PromptsUiState.Unreadable -> EmptyState(
                    message = stringResource(R.string.mb_prompts_unreadable),
                    actionLabel = stringResource(R.string.mb_settings_open_full),
                    onAction = actions.onOpenFullSillyTavern
                )
                PromptsUiState.Off -> EmptyState(
                    message = stringResource(R.string.mb_settings_off),
                    actionLabel = stringResource(R.string.mb_settings_open_full),
                    onAction = actions.onOpenFullSillyTavern
                )
                is PromptsUiState.Ready -> PromptList(uiState, actions)
            }
        }
    }
    ready?.let { Overlays(it, actions) }
}

@Composable
private fun PromptList(state: PromptsUiState.Ready, actions: PromptsActions) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        state.reset?.let { reset ->
            item(key = "reset") {
                PromptResetBanner(
                    reset,
                    R.string.mb_prompts_reset_banner,
                    canRestore = state.list.writable && !state.working,
                    onRestore = actions.onRestore,
                    onDismiss = actions.onDismissReset
                )
            }
        }
        if (!state.list.writable) {
            item(key = "unchecked") {
                InlineBanner(tone = BannerTone.Neutral, actions = {
                    TextButton(onClick = actions.onOpenFullSillyTavern) { Text(stringResource(R.string.mb_settings_open_full)) }
                }) { Text(stringResource(R.string.mb_prompts_unchecked), style = MaterialTheme.typography.bodyMedium) }
            }
        }
        items(state.list.prompts, key = { "prompt:${it.key}" }) { prompt ->
            PromptRow(
                prompt = prompt,
                actions = state.actionsFor(prompt),
                enabled = !state.working,
                onOpen = { actions.onOpen(prompt) },
                onAction = { actions.onAction(prompt, it) }
            )
        }
    }
}

/**
 * Where the reload after a save stands (while it waits), then one filled New prompt button: a new
 * prompt starts as a copy of one the user picks.
 */
@Composable
private fun BottomBar(state: PromptsUiState.Ready, reload: PromptReload, onNew: () -> Unit) {
    val line = promptReloadLine(reload)
    val canAdd = state.list.writable && state.startFrom.isNotEmpty()
    if (line == null && !canAdd) return
    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
        line?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            )
        }
        if (canAdd) {
            Button(onClick = onNew, enabled = !state.working, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.mb_prompts_new)) }
        }
    }
}

@Composable
private fun Overlays(state: PromptsUiState.Ready, actions: PromptsActions) {
    when (val sheet = state.sheet) {
        PromptsSheet.StartFrom -> StartFromSheet(state.startFrom, onPick = actions.onStartFrom, onDismiss = actions.onCloseSheet)
        is PromptsSheet.UseIn -> UsePromptSheet(
            prompt = sheet.prompt,
            profiles = state.profiles,
            onPick = { actions.onUseIn(sheet.prompt, it) },
            onDismiss = actions.onCloseSheet
        )
        null -> Unit
    }
    state.confirm?.let { PromptConfirmDialog(it, state.working, actions.onConfirm, actions.onCancelConfirm) }
    if (state.confirmRestore) {
        ConfirmDialog(
            title = stringResource(R.string.mb_prompts_restore_title),
            message = stringResource(R.string.mb_prompts_restore_message),
            confirmLabel = stringResource(R.string.mb_prompts_restore),
            onConfirm = actions.onConfirmRestore,
            onDismiss = actions.onCancelRestore
        )
    }
}

internal fun previewPrompts(writable: Boolean = true) = MemoryPromptList(
    listOf(
        MemoryPrompt("archivist", "Archivist", "You are a careful archivist.\nReturn JSON with title, content and keywords.", usedBy = listOf("Main")),
        MemoryPrompt("summary", "Summary", "You are a talented summarist.\nReturn JSON with title, content and keywords.", builtin = true, usedBy = listOf("Current SillyTavern Settings", "Side")),
        MemoryPrompt("minimal", "Minimal", builtin = true)
    ),
    writable = writable
)

@Preview(name = "Memory prompts · light", showBackground = true)
@Preview(name = "Memory prompts · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryPromptsPreview() {
    TravelingTavernTheme { MemoryPromptsContent(PromptsUiState.Ready(previewPrompts(), previewSetup().profiles), PromptsActions()) }
}

@Preview(name = "Memory prompts · delete", showBackground = true)
@Composable
private fun MemoryPromptsDeletePreview() {
    val list = previewPrompts()
    TravelingTavernTheme { MemoryPromptsContent(PromptsUiState.Ready(list, confirm = PromptConfirm.Delete(list.prompts[0])), PromptsActions()) }
}

@Preview(name = "Memory prompts · reset", showBackground = true)
@Composable
private fun MemoryPromptsResetPreview() {
    TravelingTavernTheme {
        MemoryPromptsContent(PromptsUiState.Ready(previewPrompts(), reset = PromptResetNotice(Instant.parse("2026-12-20T15:30:00Z"))), PromptsActions())
    }
}

@Preview(name = "Memory prompts · unreadable", showBackground = true)
@Composable
private fun MemoryPromptsUnreadablePreview() {
    TravelingTavernTheme { MemoryPromptsContent(PromptsUiState.Unreadable, PromptsActions()) }
}

@Preview(name = "Memory prompts · load failed", showBackground = true)
@Composable
private fun MemoryPromptsFailedPreview() {
    TravelingTavernTheme { MemoryPromptsContent(PromptsUiState.LoadFailed, PromptsActions()) }
}
