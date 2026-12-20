package com.tiffles.travelingtavern.ui.settings.memorybooks.profiles.editor

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksLimits
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileConnection
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.Choice
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.ChoiceSheet
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.ValueRow
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.connectionName
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.promptName
import com.tiffles.travelingtavern.ui.settings.memorybooks.previewSetup
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlin.math.round

/** The profile editor's taps, grouped so previews and tests stay readable. */
data class ProfileEditorActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onChange: (ProfileDraft) -> Unit = {},
    val onOpenPicker: (ProfileEditorPicker) -> Unit = {},
    val onClosePicker: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onCancelDelete: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onKeepEditing: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {}
)

@Composable
fun ProfileEditorScreen(onBack: () -> Unit, onOpenFullSillyTavern: () -> Unit, viewModel: ProfileEditorViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val failed = stringResource(R.string.mb_profiles_action_failed)
    val gone = stringResource(R.string.mb_profile_gone)
    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ProfileEditorEvent.Done -> onBack()
                ProfileEditorEvent.Failed -> snackbar.showSnackbar(failed)
                ProfileEditorEvent.Gone -> snackbar.showSnackbar(gone)
            }
        }
    }
    ProfileEditorContent(
        uiState = uiState,
        actions = ProfileEditorActions(
            onBack = viewModel::back,
            onRetry = viewModel::retry,
            onChange = viewModel::update,
            onOpenPicker = viewModel::openPicker,
            onClosePicker = viewModel::closePicker,
            onSave = viewModel::save,
            onDelete = viewModel::requestDelete,
            onConfirmDelete = viewModel::delete,
            onCancelDelete = viewModel::cancelDelete,
            onDiscard = viewModel::discard,
            onKeepEditing = viewModel::keepEditing,
            onOpenFullSillyTavern = onOpenFullSillyTavern
        ),
        snackbar = snackbar
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileEditorContent(
    uiState: ProfileEditorUiState,
    actions: ProfileEditorActions,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val editing = uiState as? ProfileEditorUiState.Editing
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (editing?.mode.isNew()) R.string.mb_profile_new_title else R.string.mb_profile_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                },
                actions = { if (editing?.canDelete == true) EditorMenu(enabled = !editing.isWorking, onDelete = actions.onDelete) }
            )
        },
        bottomBar = {
            if (editing != null) {
                Button(
                    onClick = actions.onSave,
                    enabled = editing.canSave,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp)
                ) { Text(stringResource(R.string.mb_profile_save)) }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                ProfileEditorUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                ProfileEditorUiState.LoadFailed -> InlineBanner(
                    modifier = Modifier.padding(16.dp),
                    actions = { TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.mb_settings_retry)) } }
                ) { Text(stringResource(R.string.mb_profile_load_failed), style = MaterialTheme.typography.bodyMedium) }
                ProfileEditorUiState.Gone -> EmptyState(
                    message = stringResource(R.string.mb_profile_gone),
                    actionLabel = stringResource(R.string.chat_back),
                    onAction = actions.onBack
                )
                is ProfileEditorUiState.Editing -> Fields(uiState, actions)
            }
        }
    }
    editing?.let { EditorDialogs(it, actions) }
}

@Composable
private fun EditorMenu(enabled: Boolean, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.mb_profile_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.mb_profiles_delete), color = MaterialTheme.colorScheme.error) },
                onClick = {
                    open = false
                    onDelete()
                }
            )
        }
    }
}

@Composable
private fun Fields(state: ProfileEditorUiState.Editing, actions: ProfileEditorActions) {
    val draft = state.draft
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = draft.name,
            onValueChange = { actions.onChange(draft.copy(name = it)) },
            label = { Text(stringResource(R.string.mb_profile_name)) },
            enabled = state.access.name && !state.isWorking,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        ValueRow(
            title = stringResource(R.string.mb_profile_connection),
            value = connectionName(draft.connection),
            enabled = state.access.connection && !state.isWorking,
            onClick = { actions.onOpenPicker(ProfileEditorPicker.Connection) }
        )
        if (state.showsModel) ModelFields(state, actions)
        PromptRow(state, actions)
        SwitchRow(
            label = stringResource(R.string.mb_profile_default),
            supporting = stringResource(R.string.mb_profile_default_detail),
            checked = draft.makeDefault,
            enabled = state.access.makeDefault && !state.isWorking,
            onCheckedChange = { actions.onChange(draft.copy(makeDefault = it)) },
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Notes(state, actions)
    }
}

@Composable
private fun ModelFields(state: ProfileEditorUiState.Editing, actions: ProfileEditorActions) {
    val draft = state.draft
    val enabled = state.access.connection && !state.isWorking
    OutlinedTextField(
        value = draft.model,
        onValueChange = { actions.onChange(draft.copy(model = it)) },
        label = { Text(stringResource(R.string.mb_profile_model)) },
        supportingText = { Text(stringResource(R.string.mb_profile_model_hint)) },
        enabled = enabled,
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    )
    val locale = LocalConfiguration.current.locales[0]
    val temperature = String.format(locale, "%.1f", draft.temperature)
    val label = stringResource(R.string.mb_profile_temperature)
    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(temperature, style = MaterialTheme.typography.bodyLarge)
        }
        Slider(
            value = draft.temperature.toFloat(),
            onValueChange = { actions.onChange(draft.copy(temperature = round(it * 10) / 10.0)) },
            valueRange = MemoryBooksLimits.TEMPERATURE.start.toFloat()..MemoryBooksLimits.TEMPERATURE.endInclusive.toFloat(),
            steps = TEMPERATURE_STEPS,
            enabled = enabled,
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = temperature
            }
        )
    }
}

private fun ProfileEditorMode?.isNew(): Boolean = this == ProfileEditorMode.New || this == ProfileEditorMode.Duplicate

/** 0.0 to 2.0 in tenths: 19 stops between the ends. */
private const val TEMPERATURE_STEPS = 19

@Composable
private fun PromptRow(state: ProfileEditorUiState.Editing, actions: ProfileEditorActions) {
    val names = state.prompts.orEmpty().associate { it.key to it.name }
    ValueRow(
        title = stringResource(R.string.mb_profile_prompt),
        value = promptName(state.draft.prompt, names, state.source.oldCustomPrompt),
        enabled = state.access.prompt && !state.isWorking,
        onClick = { actions.onOpenPicker(ProfileEditorPicker.Prompt) }
    )
    val why = when {
        state.source.lock != null -> null
        state.source.oldCustomPrompt -> R.string.mb_profile_custom_prompt
        state.prompts == null -> R.string.mb_profile_prompts_unreadable
        else -> null
    }
    why?.let { NoteText(stringResource(it)) }
}

@Composable
private fun Notes(state: ProfileEditorUiState.Editing, actions: ProfileEditorActions) {
    state.notes.forEach { note ->
        NoteText(
            stringResource(
                when (note) {
                    ProfileNote.Builtin -> R.string.mb_profile_builtin
                    ProfileNote.OwnKey -> R.string.mb_profile_read_only_own_key
                    ProfileNote.BoundConnection -> R.string.mb_profile_read_only_bound
                    ProfileNote.Unknown -> R.string.mb_profile_read_only_unknown
                    ProfileNote.CopyKeepsConnection -> R.string.mb_profile_copy_read_only
                    ProfileNote.LastProfile -> R.string.mb_profile_last
                }
            )
        )
    }
    if (state.mode == ProfileEditorMode.Edit && state.source.lock != null) {
        OutlinedButton(onClick = actions.onOpenFullSillyTavern, modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(stringResource(R.string.mb_profile_edit_in_full))
        }
    }
    NoteText(stringResource(R.string.mb_profile_more_in_full))
}

@Composable
private fun NoteText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun EditorDialogs(state: ProfileEditorUiState.Editing, actions: ProfileEditorActions) {
    when (state.picker) {
        ProfileEditorPicker.Connection -> ChoiceSheet(
            title = stringResource(R.string.mb_profile_connection),
            choices = connectionChoices(state.providers, state.original.connection),
            selected = state.draft.connection,
            onPick = {
                actions.onChange(state.draft.copy(connection = it))
                actions.onClosePicker()
            },
            onDismiss = actions.onClosePicker
        )
        ProfileEditorPicker.Prompt -> ChoiceSheet(
            title = stringResource(R.string.mb_profile_prompt),
            choices = promptChoices(state.prompts.orEmpty(), state.draft.prompt),
            selected = state.draft.prompt,
            onPick = {
                actions.onChange(state.draft.copy(prompt = it))
                actions.onClosePicker()
            },
            onDismiss = actions.onClosePicker
        )
        null -> Unit
    }
    if (state.showDiscard) {
        DiscardChangesDialog(
            title = stringResource(if (state.mode == ProfileEditorMode.Edit) R.string.discard_changes_title else R.string.mb_profile_discard_new_title),
            onDiscard = actions.onDiscard,
            onKeepEditing = actions.onKeepEditing
        )
    }
    if (state.confirmDelete) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.mb_profiles_delete_title),
            warning = stringResource(R.string.mb_profiles_delete_warning, state.source.name),
            message = stringResource(R.string.mb_profiles_delete_message),
            confirmLabel = stringResource(R.string.mb_profiles_delete_confirm),
            onConfirm = actions.onConfirmDelete,
            onDismiss = actions.onCancelDelete,
            isWorking = state.isWorking
        )
    }
}

/**
 * Same as SillyTavern and Memory Books' providers. Custom only for a profile that has it already: a
 * new Custom connection needs an address, set in full SillyTavern (as Full Manual, never offered).
 */
@Composable
private fun connectionChoices(providers: List<ProfileConnection.Provider>, current: ProfileConnection): List<Choice<ProfileConnection>> {
    val custom = listOf(ProfileConnection.Custom).filter { it == current }
    return (listOf(ProfileConnection.SameAsSillyTavern) + providers + custom).map { Choice(it, connectionName(it)) }
}

/** The prompt file's prompts; the profile's own key too when the file doesn't list it. */
@Composable
private fun promptChoices(prompts: List<MemoryPrompt>, current: String?): List<Choice<String>> {
    val listed = prompts.map { Choice(it.key, it.name) }
    val missing = current?.takeIf { key -> key.isNotEmpty() && prompts.none { it.key == key } }
    return listed + listOfNotNull(missing?.let { Choice(it, it) })
}

@Preview(name = "Profile editor · light", showBackground = true)
@Preview(name = "Profile editor · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProfileEditorPreview() {
    val setup = previewSetup()
    val state = editingState(ProfileEditorMode.Edit, setup.profiles[1], setup, listOf(MemoryPrompt("comprehensive", "Comprehensive")))
    TravelingTavernTheme { ProfileEditorContent(state, ProfileEditorActions()) }
}

@Preview(name = "Profile editor · built-in", showBackground = true)
@Composable
private fun ProfileEditorBuiltinPreview() {
    val setup = previewSetup()
    val state = editingState(ProfileEditorMode.Edit, setup.profiles[0], setup, listOf(MemoryPrompt("summary", "Summary")))
    TravelingTavernTheme { ProfileEditorContent(state, ProfileEditorActions()) }
}

@Preview(name = "Profile editor · gone", showBackground = true)
@Composable
private fun ProfileEditorGonePreview() {
    TravelingTavernTheme { ProfileEditorContent(ProfileEditorUiState.Gone, ProfileEditorActions()) }
}
