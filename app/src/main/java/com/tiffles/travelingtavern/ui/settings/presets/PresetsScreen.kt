package com.tiffles.travelingtavern.ui.settings.presets

import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.presets.PresetNameError
import com.tiffles.travelingtavern.domain.model.presets.RulesState
import com.tiffles.travelingtavern.ui.components.ConnectionBanner
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.boldStart
import com.tiffles.travelingtavern.ui.components.dialogs.NameDialog
import com.tiffles.travelingtavern.ui.components.rememberFilePicker
import com.tiffles.travelingtavern.ui.settings.presets.components.ImportEvents
import com.tiffles.travelingtavern.ui.settings.presets.components.ImportPresetSheet
import com.tiffles.travelingtavern.ui.settings.presets.components.PresetRow
import com.tiffles.travelingtavern.ui.settings.presets.components.UnsavedChangesSheet
import com.tiffles.travelingtavern.ui.settings.presets.components.text
import com.tiffles.travelingtavern.ui.settings.presets.rules.TextRulesPage
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Presets, opened from its Settings row. Full-screen: no bottom bar. */
@Composable
fun PresetsScreen(
    onBack: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: PresetsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.notices.collect { snackbar.showSnackbar(it.text(resources)) }
    }
    val defaultName = stringResource(R.string.presets_add_default_name)
    val filePicker = rememberFilePicker(onPicked = { viewModel.importFile(it, defaultName) })
    PresetsContent(
        uiState = uiState,
        actions = PresetsActions(
            onBack = onBack,
            onRetry = viewModel::retry,
            onOpenServerSettings = onOpenServerSettings,
            onOpenFullSillyTavern = onOpenFullSillyTavern,
            onUse = viewModel::use,
            onSaveCopy = viewModel::saveCopyAndSwitch,
            onDropChanges = viewModel::switchWithoutSaving,
            onDismissUnsaved = viewModel::dismissUnsaved,
            onRename = viewModel::startRename,
            onNameChange = viewModel::setName,
            onSaveName = viewModel::saveName,
            onDismissRename = viewModel::dismissRename,
            onOpenRules = viewModel::openRules,
            onSwitchRules = viewModel::setRulesOn,
            onRetryRules = viewModel::retryRules,
            onCloseRules = viewModel::closeRules,
            import = ImportEvents(
                onNameChange = viewModel::setImportName,
                onUseRulesChange = viewModel::setRulesOn,
                onSeeRules = viewModel::showImportRules,
                onAdd = viewModel::addImport,
                onChooseFile = filePicker,
                onClose = viewModel::closeImport
            )
        ),
        snackbar = snackbar
    )
}

/** Everything the stateless content can ask for. */
data class PresetsActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onOpenServerSettings: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {},
    val onUse: (String) -> Unit = {},
    val onSaveCopy: () -> Unit = {},
    val onDropChanges: () -> Unit = {},
    val onDismissUnsaved: () -> Unit = {},
    val onRename: (String) -> Unit = {},
    val onNameChange: (String) -> Unit = {},
    val onSaveName: () -> Unit = {},
    val onDismissRename: () -> Unit = {},
    val onOpenRules: (String) -> Unit = {},
    val onSwitchRules: (Boolean) -> Unit = {},
    val onRetryRules: () -> Unit = {},
    val onCloseRules: () -> Unit = {},
    val import: ImportEvents = ImportEvents()
)

@Composable
fun PresetsContent(
    uiState: PresetsUiState,
    actions: PresetsActions,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    var showsInfo by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val content = uiState as? PresetsUiState.Content
    content?.rulesPage?.let {
        return TextRulesPage(it, onSwitch = actions.onSwitchRules, onRetry = actions.onRetryRules, onBack = actions.onCloseRules, modifier, snackbar)
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { PresetsTopBar(onBack = actions.onBack, onInfo = { showsInfo = true }) },
        bottomBar = { if (content != null) ImportBar(content, actions.import.onChooseFile) },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                PresetsUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                is PresetsUiState.Error -> ConnectionBanner(
                    error = uiState.error,
                    onRetry = actions.onRetry,
                    onOpenServerSettings = actions.onOpenServerSettings,
                    onOpenFullSillyTavern = actions.onOpenFullSillyTavern,
                    modifier = Modifier.padding(16.dp)
                )
                is PresetsUiState.OtherApi -> OtherApiText(uiState.apiName, actions.onOpenFullSillyTavern)
                is PresetsUiState.Content -> PresetList(uiState, actions, listState)
            }
        }
    }
    if (content != null) PresetsDialogs(content, actions)
    if (showsInfo) PresetsInfo(onDismiss = { showsInfo = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetsTopBar(onBack: () -> Unit, onInfo: () -> Unit) {
    TopAppBar(
        title = { Text(stringResource(R.string.presets_title)) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
            }
        },
        actions = {
            IconButton(onClick = onInfo) {
                Icon(painterResource(R.drawable.ic_info), contentDescription = stringResource(R.string.presets_info_title))
            }
        }
    )
}

@Composable
private fun PresetList(content: PresetsUiState.Content, actions: PresetsActions, state: LazyListState) {
    LazyColumn(state = state, modifier = Modifier.fillMaxSize().selectableGroup(), contentPadding = PaddingValues(vertical = 8.dp)) {
        item(contentType = "intro") {
            Text(
                stringResource(R.string.presets_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            )
        }
        items(content.names) { name ->
            PresetRow(
                name = name,
                selected = name == content.selected,
                isSwitching = name == content.switchingTo,
                enabled = content.canChange,
                onUse = { actions.onUse(name) },
                onRename = { actions.onRename(name) },
                onOpenRules = { actions.onOpenRules(name) },
                rules = content.rules[name]
            )
        }
    }
}

@Composable
private fun ImportBar(content: PresetsUiState.Content, onImport: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(
            onClick = onImport,
            enabled = content.canChange,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            if (content.importing == ImportStep.Opening) OpeningSpinner() else Text(stringResource(R.string.presets_import))
        }
        if (content.generating) {
            Text(
                stringResource(R.string.presets_generating),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

/** A file from an online drive can take a while to open. */
@Composable
private fun OpeningSpinner() {
    val opening = stringResource(R.string.presets_import_opening)
    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp).semantics { contentDescription = opening })
}

@Composable
private fun OtherApiText(apiName: String, onOpenFullSillyTavern: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.presets_other_api, apiName),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(
            onClick = onOpenFullSillyTavern,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.webview_open_full)) }
    }
}

@Composable
private fun PresetsDialogs(content: PresetsUiState.Content, actions: PresetsActions) {
    ImportPresetSheet(content, actions.import)
    content.unsaved?.let { sheet ->
        UnsavedChangesSheet(
            sheet = sheet,
            current = content.selected,
            enabled = content.canChange,
            generating = content.generating,
            onSaveCopy = actions.onSaveCopy,
            onDrop = actions.onDropChanges,
            onDismiss = actions.onDismissUnsaved
        )
    }
    content.renaming?.let { dialog ->
        NameDialog(
            title = stringResource(R.string.presets_rename_title),
            name = dialog.name,
            confirmLabel = stringResource(R.string.presets_save),
            canConfirm = content.canSaveName,
            onNameChange = actions.onNameChange,
            onConfirm = actions.onSaveName,
            onDismiss = actions.onDismissRename,
            error = content.renameLine(dialog)?.let { stringResource(it) },
            isQuietError = content.nameError == PresetNameError.Empty || content.waitsToRename(dialog),
            busy = dialog.isSaving,
            busyLabel = stringResource(R.string.presets_saving)
        )
    }
}

/** Save is off only because something is being written. */
private fun PresetsUiState.Content.waitsToRename(dialog: RenameDialog) = generating && nameError == null && !dialog.isSaving

/** The line under the name, null for none. */
private fun PresetsUiState.Content.renameLine(dialog: RenameDialog): Int? = when {
    waitsToRename(dialog) -> R.string.presets_generating
    dialog.failed -> R.string.presets_rename_failed
    else -> nameError?.text()
}

@Composable
private fun PresetsInfo(onDismiss: () -> Unit) {
    InfoSheet(
        title = stringResource(R.string.presets_info_title),
        paragraphs = listOf(
            AnnotatedString(stringResource(R.string.presets_info_what)),
            AnnotatedString(stringResource(R.string.presets_info_files)),
            boldStart(stringResource(R.string.presets_info_same_bold), " " + stringResource(R.string.presets_info_same)),
            boldStart(stringResource(R.string.presets_info_profiles_bold), " " + stringResource(R.string.presets_info_profiles))
        ),
        onDismiss = onDismiss
    )
}

private fun PresetsNotice.text(resources: Resources): String = when (this) {
    PresetsNotice.SwitchFailed -> resources.getString(R.string.presets_switch_failed)
    PresetsNotice.CopyFailed -> resources.getString(R.string.presets_copy_failed)
    PresetsNotice.BothThere -> resources.getString(R.string.presets_both_there)
    PresetsNotice.NoAnswer -> resources.getString(R.string.presets_no_answer)
    PresetsNotice.RulesNotChanged -> resources.getString(R.string.text_rules_change_failed)
    is PresetsNotice.Added -> resources.getString(R.string.presets_added, name)
    is PresetsNotice.AddedNotSwitched -> resources.getString(R.string.presets_added_not_switched, name)
}

private val previewContent = PresetsUiState.Content(
    listOf("Default", "Evening Stories v3", "Short and Snappy"),
    selected = "Default",
    rules = mapOf("Evening Stories v3" to RulesState(4, on = false))
)

@Preview(name = "List · light", showBackground = true)
@Preview(name = "List · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PresetsListPreview() = PresetsPreview(previewContent)

@Preview(name = "Switching", showBackground = true)
@Composable
private fun PresetsSwitchingPreview() = PresetsPreview(previewContent.copy(switchingTo = "Short and Snappy"))

@Preview(name = "Generating", showBackground = true)
@Composable
private fun PresetsGeneratingPreview() = PresetsPreview(previewContent.copy(generating = true))

@Preview(name = "Other API · light", showBackground = true)
@Preview(name = "Other API · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PresetsOtherApiPreview() = PresetsPreview(PresetsUiState.OtherApi("Text Completion"))

@Preview(name = "Error", showBackground = true)
@Composable
private fun PresetsErrorPreview() = PresetsPreview(PresetsUiState.Error(PageError.Unreachable))

@Composable
private fun PresetsPreview(uiState: PresetsUiState) {
    TravelingTavernTheme { PresetsContent(uiState = uiState, actions = PresetsActions()) }
}
