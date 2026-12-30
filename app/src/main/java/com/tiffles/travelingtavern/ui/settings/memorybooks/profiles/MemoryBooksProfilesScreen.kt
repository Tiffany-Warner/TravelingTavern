package com.tiffles.travelingtavern.ui.settings.memorybooks.profiles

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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileRef
import com.tiffles.travelingtavern.ui.components.ConnectionBanner
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.settings.memorybooks.previewSetup
import com.tiffles.travelingtavern.ui.settings.memorybooks.profiles.components.ProfileCard
import com.tiffles.travelingtavern.ui.settings.memorybooks.profiles.editor.ProfileEditorMode
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Profiles screen's taps, grouped so previews and tests stay readable. */
data class ProfilesActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRetryPage: () -> Unit = {},
    val onOpen: (ProfileRef) -> Unit = {},
    val onNew: (source: ProfileRef) -> Unit = {},
    val onDuplicate: (ProfileRef) -> Unit = {},
    val onMakeDefault: (MemoryBooksProfile) -> Unit = {},
    val onDelete: (MemoryBooksProfile) -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onCancelDelete: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {},
    val onOpenServerSettings: () -> Unit = {}
)

/** Settings → Memory Books → Profiles. Opening one, New profile and Duplicate open the profile editor. */
@Composable
fun MemoryBooksProfilesScreen(
    onBack: () -> Unit,
    onOpenEditor: (mode: ProfileEditorMode, profile: ProfileRef) -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    onOpenServerSettings: () -> Unit,
    viewModel: MemoryBooksProfilesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val failed = stringResource(R.string.mb_profiles_action_failed)
    LaunchedEffect(viewModel) { viewModel.actionFailed.collect { snackbar.showSnackbar(failed) } }
    MemoryBooksProfilesContent(
        uiState = uiState,
        actions = ProfilesActions(
            onBack = onBack,
            onRetry = viewModel::retry,
            onRetryPage = viewModel::retryPage,
            onOpen = { onOpenEditor(ProfileEditorMode.Edit, it) },
            onNew = { onOpenEditor(ProfileEditorMode.New, it) },
            onDuplicate = { onOpenEditor(ProfileEditorMode.Duplicate, it) },
            onMakeDefault = viewModel::makeDefault,
            onDelete = viewModel::requestDelete,
            onConfirmDelete = viewModel::delete,
            onCancelDelete = viewModel::cancelDelete,
            onOpenFullSillyTavern = onOpenFullSillyTavern,
            onOpenServerSettings = onOpenServerSettings
        ),
        snackbar = snackbar
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryBooksProfilesContent(
    uiState: ProfilesUiState,
    actions: ProfilesActions,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val ready = uiState as? ProfilesUiState.Ready
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.mb_profiles_title))
                        Text(
                            stringResource(R.string.mb_profiles_subtitle),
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
        bottomBar = { ready?.let { NewProfileBar(it, actions.onNew) } },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                ProfilesUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                is ProfilesUiState.ServerError -> ConnectionBanner(
                    error = uiState.error,
                    onRetry = actions.onRetryPage,
                    onOpenServerSettings = actions.onOpenServerSettings,
                    onOpenFullSillyTavern = actions.onOpenFullSillyTavern,
                    modifier = Modifier.padding(16.dp)
                )
                ProfilesUiState.LoadFailed -> InlineBanner(
                    modifier = Modifier.padding(16.dp),
                    actions = { TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.mb_settings_retry)) } }
                ) { Text(stringResource(R.string.mb_profiles_load_failed), style = MaterialTheme.typography.bodyMedium) }
                ProfilesUiState.Off -> EmptyState(
                    message = stringResource(R.string.mb_settings_off),
                    actionLabel = stringResource(R.string.mb_settings_open_full),
                    onAction = actions.onOpenFullSillyTavern
                )
                is ProfilesUiState.Ready -> ProfileList(uiState, actions)
            }
        }
    }
    ready?.confirmDelete?.let { DeleteDialog(it, ready.working, actions) }
}

@Composable
private fun ProfileList(state: ProfilesUiState.Ready, actions: ProfilesActions) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(state.setup.profiles, key = { "${it.key}#${it.index}" }) { profile ->
            ProfileCard(
                profile = profile,
                isDefault = state.setup.isDefault(profile),
                promptNames = state.promptNames,
                actions = state.actionsFor(profile),
                enabled = !state.working && profile.canOpen,
                onOpen = { actions.onOpen(profile.ref) },
                onAction = { action ->
                    when (action) {
                        ProfileAction.MakeDefault -> actions.onMakeDefault(profile)
                        ProfileAction.Duplicate -> actions.onDuplicate(profile.ref)
                        ProfileAction.Delete -> actions.onDelete(profile)
                    }
                }
            )
        }
        item(key = "footer") {
            Text(
                stringResource(R.string.mb_profiles_footer),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
            )
        }
    }
}

/** One filled New profile button: a new profile starts as a copy of the default. */
@Composable
private fun NewProfileBar(state: ProfilesUiState.Ready, onNew: (ProfileRef) -> Unit) {
    val source = state.setup.defaultProfile?.takeIf { it.canOpen } ?: return
    Button(
        onClick = { onNew(source.ref) },
        enabled = !state.working,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)
    ) { Text(stringResource(R.string.mb_profiles_new)) }
}

@Composable
private fun DeleteDialog(profile: MemoryBooksProfile, working: Boolean, actions: ProfilesActions) {
    ConfirmDeleteDialog(
        title = stringResource(R.string.mb_profiles_delete_title),
        warning = stringResource(R.string.mb_profiles_delete_warning, profile.name),
        message = stringResource(R.string.mb_profiles_delete_message),
        confirmLabel = stringResource(R.string.mb_profiles_delete_confirm),
        onConfirm = actions.onConfirmDelete,
        onDismiss = actions.onCancelDelete,
        isWorking = working
    )
}

@Preview(name = "Profiles · light", showBackground = true)
@Preview(name = "Profiles · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProfilesPreview() {
    TravelingTavernTheme {
        MemoryBooksProfilesContent(
            ProfilesUiState.Ready(previewSetup(), promptNames = mapOf("summary" to "Summary", "comprehensive" to "Comprehensive")),
            ProfilesActions()
        )
    }
}

@Preview(name = "Profiles · delete", showBackground = true)
@Composable
private fun ProfilesDeletePreview() {
    val setup = previewSetup()
    TravelingTavernTheme { MemoryBooksProfilesContent(ProfilesUiState.Ready(setup, confirmDelete = setup.profiles[1]), ProfilesActions()) }
}

@Preview(name = "Profiles · load failed", showBackground = true)
@Composable
private fun ProfilesFailedPreview() {
    TravelingTavernTheme { MemoryBooksProfilesContent(ProfilesUiState.LoadFailed, ProfilesActions()) }
}
