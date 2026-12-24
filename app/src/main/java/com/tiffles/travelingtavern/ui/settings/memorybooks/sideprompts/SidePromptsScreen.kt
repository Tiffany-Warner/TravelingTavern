package com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts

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
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptList
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptRuns
import com.tiffles.travelingtavern.ui.components.BannerTone
import com.tiffles.travelingtavern.ui.components.ConnectionBanner
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.PromptResetBanner
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.promptReloadLine
import com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts.components.SidePromptRow
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import java.time.Instant

/** The side prompt list's taps, grouped so previews and tests stay readable. */
data class SidePromptsActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRetryPage: () -> Unit = {},
    val onOpenServerSettings: () -> Unit = {},
    val onOpen: (SidePrompt) -> Unit = {},
    val onSwitch: (SidePrompt, Boolean) -> Unit = { _, _ -> },
    val onOpenFullSillyTavern: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onConfirmRestore: () -> Unit = {},
    val onCancelRestore: () -> Unit = {},
    val onDismissReset: () -> Unit = {}
)

/** Settings → Memory Books → Side prompts. Opening one opens the side prompt editor. */
@Composable
fun SidePromptsScreen(
    onBack: () -> Unit,
    onOpenEditor: (key: String) -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    onOpenServerSettings: () -> Unit,
    viewModel: SidePromptsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val reload by viewModel.reload.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val failed = stringResource(R.string.mb_prompts_action_failed)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                SidePromptsEvent.Failed -> snackbar.showSnackbar(failed)
            }
        }
    }
    SidePromptsContent(
        uiState = uiState,
        reload = reload,
        actions = SidePromptsActions(
            onBack = onBack,
            onRetry = viewModel::retry,
            onRetryPage = viewModel::retryPage,
            onOpenServerSettings = onOpenServerSettings,
            onOpen = { onOpenEditor(it.key) },
            onSwitch = viewModel::setEnabled,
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
fun SidePromptsContent(
    uiState: SidePromptsUiState,
    actions: SidePromptsActions,
    modifier: Modifier = Modifier,
    reload: PromptReload = PromptReload.Idle,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val ready = uiState as? SidePromptsUiState.Ready
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.mb_side_title))
                        Text(
                            stringResource(R.string.mb_side_subtitle),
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
        bottomBar = { if (ready != null) ReloadLine(reload) },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                SidePromptsUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                is SidePromptsUiState.ServerError -> ConnectionBanner(
                    error = uiState.error,
                    onRetry = actions.onRetryPage,
                    onOpenServerSettings = actions.onOpenServerSettings,
                    onOpenFullSillyTavern = actions.onOpenFullSillyTavern,
                    modifier = Modifier.padding(16.dp)
                )
                SidePromptsUiState.LoadFailed -> InlineBanner(
                    modifier = Modifier.padding(16.dp),
                    actions = { TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.mb_settings_retry)) } }
                ) { Text(stringResource(R.string.mb_side_load_failed), style = MaterialTheme.typography.bodyMedium) }
                SidePromptsUiState.Unreadable -> EmptyState(
                    message = stringResource(R.string.mb_side_unreadable),
                    actionLabel = stringResource(R.string.mb_settings_open_full),
                    onAction = actions.onOpenFullSillyTavern
                )
                SidePromptsUiState.Off -> EmptyState(
                    message = stringResource(R.string.mb_settings_off),
                    actionLabel = stringResource(R.string.mb_settings_open_full),
                    onAction = actions.onOpenFullSillyTavern
                )
                is SidePromptsUiState.Ready -> SidePromptList(uiState, actions)
            }
        }
    }
    if (ready?.confirmRestore == true) {
        ConfirmDialog(
            title = stringResource(R.string.mb_side_restore_title),
            message = stringResource(R.string.mb_side_restore_message),
            confirmLabel = stringResource(R.string.mb_prompts_restore),
            onConfirm = actions.onConfirmRestore,
            onDismiss = actions.onCancelRestore
        )
    }
}

@Composable
private fun SidePromptList(state: SidePromptsUiState.Ready, actions: SidePromptsActions) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        state.reset?.let { reset ->
            item(key = "reset") {
                PromptResetBanner(
                    reset,
                    R.string.mb_side_reset_banner,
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
                }) { Text(stringResource(R.string.mb_side_unchecked), style = MaterialTheme.typography.bodyMedium) }
            }
        }
        if (state.list.hasSets) {
            item(key = "sets") {
                Text(
                    stringResource(R.string.mb_side_sets_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
        }
        items(state.list.prompts, key = { "prompt:${it.key}" }) { prompt ->
            SidePromptRow(
                prompt = prompt,
                enabled = state.shownEnabled(prompt),
                canSwitch = state.canSwitch,
                canOpen = !state.working,
                onOpen = { actions.onOpen(prompt) },
                onSwitch = { actions.onSwitch(prompt, it) }
            )
        }
    }
}

/** Where the reload after a save stands, while it waits; nothing otherwise. */
@Composable
private fun ReloadLine(reload: PromptReload) {
    val line = promptReloadLine(reload) ?: return
    Text(
        line,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)
    )
}

internal fun previewSidePrompts(writable: Boolean = true, hasSets: Boolean = false) = SidePromptList(
    listOf(
        SidePrompt("plotpoints", "Plotpoints", enabled = true, prompt = "Analyze the scene for plot threads.", responseFormat = "=== Plot Points ===",
            runs = SidePromptRuns(afterMemory = true, byHand = true), builtin = true),
        SidePrompt("weather", "Weather", enabled = false, prompt = "Track the weather.", responseFormat = "",
            runs = SidePromptRuns(everyMessages = 25)),
        SidePrompt("notes", "Notes", enabled = false, prompt = "Keep notes on {{topic}}.", responseFormat = "", runs = SidePromptRuns(byHand = true)),
        SidePrompt("clip-review", "Memory Assistance", enabled = false, prompt = "Review clips.", responseFormat = "", assistance = true, builtin = true)
    ),
    writable = writable,
    hasSets = hasSets
)

@Preview(name = "Side prompts · light", showBackground = true)
@Preview(name = "Side prompts · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SidePromptsPreview() {
    TravelingTavernTheme { SidePromptsContent(SidePromptsUiState.Ready(previewSidePrompts(hasSets = true)), SidePromptsActions()) }
}

@Preview(name = "Side prompts · reset", showBackground = true)
@Composable
private fun SidePromptsResetPreview() {
    TravelingTavernTheme {
        SidePromptsContent(SidePromptsUiState.Ready(previewSidePrompts(), reset = PromptResetNotice(Instant.parse("2026-12-20T15:30:00Z"))), SidePromptsActions())
    }
}

@Preview(name = "Side prompts · unreadable", showBackground = true)
@Composable
private fun SidePromptsUnreadablePreview() {
    TravelingTavernTheme { SidePromptsContent(SidePromptsUiState.Unreadable, SidePromptsActions()) }
}

@Preview(name = "Side prompts · load failed", showBackground = true)
@Composable
private fun SidePromptsFailedPreview() {
    TravelingTavernTheme { SidePromptsContent(SidePromptsUiState.LoadFailed, SidePromptsActions()) }
}
