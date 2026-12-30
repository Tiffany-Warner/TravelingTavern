package com.tiffles.travelingtavern.ui.apiconnections

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiChoice
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiForm
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiSetup
import com.tiffles.travelingtavern.domain.model.apiconnections.KeyRule
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelKind
import com.tiffles.travelingtavern.ui.apiconnections.components.ApiDropdownField
import com.tiffles.travelingtavern.ui.apiconnections.components.ApiErrorBanner
import com.tiffles.travelingtavern.ui.apiconnections.components.ApiKeyField
import com.tiffles.travelingtavern.ui.apiconnections.components.ApiStatusLine
import com.tiffles.travelingtavern.ui.apiconnections.components.ApiValueRow
import com.tiffles.travelingtavern.ui.apiconnections.components.DropdownChoice
import com.tiffles.travelingtavern.ui.apiconnections.components.ProfileActions
import com.tiffles.travelingtavern.ui.apiconnections.components.ProfileNameDialogView
import com.tiffles.travelingtavern.ui.apiconnections.components.ProfileSection
import com.tiffles.travelingtavern.ui.apiconnections.components.ProfileSheet
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.components.ConnectionBanner
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** API connections, opened from its Settings row. Full-screen: no bottom bar. */
@Composable
fun ApiConnectionsScreen(
    onClose: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: ApiConnectionsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ApiConnectionsEvent.Close -> onClose()
                ApiConnectionsEvent.OpenModels -> onOpenModels()
                is ApiConnectionsEvent.TestResult -> snackbarHostState.showSnackbar(
                    resources.getString(if (event.answered) R.string.api_test_answered else R.string.api_test_no_answer)
                )
                is ApiConnectionsEvent.ProfileSaved -> snackbarHostState.showSnackbar(
                    resources.getString(R.string.api_profile_saved, event.name)
                )
            }
        }
    }
    // Only whether the field has text reaches the ViewModel's state, never the key.
    LaunchedEffect(viewModel.keyField) {
        snapshotFlow { viewModel.keyField.text.isNotEmpty() }.collect(viewModel::onKeyChanged)
    }
    // A shown key is masked again whenever the screen leaves view (model list, background).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.hideKey() }
    // The system Back goes the same way as the top bar's: it asks first when something would be lost.
    BackHandler(onBack = viewModel::back)

    ApiConnectionsContent(
        uiState = uiState,
        keyField = viewModel.keyField,
        snackbarHostState = snackbarHostState,
        actions = ApiConnectionsActions(
            onBack = viewModel::back,
            onRetry = viewModel::retry,
            onOpenServerSettings = onOpenServerSettings,
            onOpenFullSillyTavern = onOpenFullSillyTavern,
            onSelectApi = viewModel::selectApi,
            onSelectChoice = viewModel::selectChoice,
            onAddressChange = viewModel::setAddress,
            onModelChange = viewModel::setModel,
            onAutoConnectChange = viewModel::setAutoConnect,
            onConnect = viewModel::connect,
            onConnectUnencrypted = viewModel::connectUnencrypted,
            onDismissUnencrypted = viewModel::dismissUnencrypted,
            onToggleKeyVisible = viewModel::toggleKeyVisible,
            onTestMessage = viewModel::testMessage,
            onOpenModels = viewModel::openModels,
            profile = ProfileActions(
                onOpen = viewModel::openProfiles,
                onNew = viewModel::newProfile,
                onSave = viewModel::saveProfile,
                onRename = viewModel::renameProfile,
                onDelete = viewModel::askDeleteProfile
            ),
            onPickProfile = viewModel::pickProfile,
            onDismissProfiles = viewModel::dismissProfiles,
            onProfileNameChange = viewModel::setProfileName,
            onConfirmProfileName = viewModel::confirmProfileName,
            onDismissProfileName = viewModel::dismissNameDialog,
            onConfirmDeleteProfile = viewModel::confirmDeleteProfile,
            onDismissDeleteProfile = viewModel::dismissDeleteProfile,
            onDiscard = viewModel::discard,
            onKeepEditing = viewModel::keepEditing
        )
    )
}

/** Everything the stateless content can ask for. */
data class ApiConnectionsActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onOpenServerSettings: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {},
    val onSelectApi: (String) -> Unit = {},
    val onSelectChoice: (String) -> Unit = {},
    val onAddressChange: (String) -> Unit = {},
    val onModelChange: (String) -> Unit = {},
    val onAutoConnectChange: (Boolean) -> Unit = {},
    val onConnect: () -> Unit = {},
    val onConnectUnencrypted: () -> Unit = {},
    val onDismissUnencrypted: () -> Unit = {},
    val onToggleKeyVisible: () -> Unit = {},
    val onTestMessage: () -> Unit = {},
    val onOpenModels: () -> Unit = {},
    val profile: ProfileActions = ProfileActions(),
    val onPickProfile: (String?) -> Unit = {},
    val onDismissProfiles: () -> Unit = {},
    val onProfileNameChange: (String) -> Unit = {},
    val onConfirmProfileName: () -> Unit = {},
    val onDismissProfileName: () -> Unit = {},
    val onConfirmDeleteProfile: () -> Unit = {},
    val onDismissDeleteProfile: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onKeepEditing: () -> Unit = {}
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiConnectionsContent(
    uiState: ApiConnectionsUiState,
    keyField: TextFieldState,
    actions: ApiConnectionsActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.api_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        bottomBar = { (uiState as? ApiConnectionsUiState.Content)?.let { ConnectBar(it, actions) } }
    ) { innerPadding ->
        val inner = Modifier.padding(innerPadding)
        when (uiState) {
            ApiConnectionsUiState.Loading -> Box(inner.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is ApiConnectionsUiState.Error -> ConnectionBanner(
                error = uiState.error,
                onRetry = actions.onRetry,
                onOpenServerSettings = actions.onOpenServerSettings,
                onOpenFullSillyTavern = actions.onOpenFullSillyTavern,
                modifier = inner.padding(16.dp)
            )
            is ApiConnectionsUiState.Content -> ConnectionForm(uiState, keyField, actions, inner)
        }
    }
    (uiState as? ApiConnectionsUiState.Content)?.let { ContentDialogs(it, actions) }
}

/** The discard dialog, Connect's question and the profile sheet and dialogs, over the form. */
@Composable
private fun ContentDialogs(content: ApiConnectionsUiState.Content, actions: ApiConnectionsActions) {
    if (content.showDiscard) {
        DiscardChangesDialog(
            title = stringResource(R.string.discard_changes_title),
            onDiscard = actions.onDiscard,
            onKeepEditing = actions.onKeepEditing
        )
    }
    if (content.confirmUnencrypted) {
        ConfirmDialog(
            title = stringResource(R.string.api_unencrypted_title),
            message = stringResource(R.string.api_unencrypted_message),
            confirmLabel = stringResource(R.string.api_connect),
            onConfirm = actions.onConnectUnencrypted,
            onDismiss = actions.onDismissUnencrypted
        )
    }
    if (content.profileSheet) {
        ProfileSheet(
            profiles = content.connection.profiles,
            selectedId = content.connection.selectedProfileId,
            enabled = content.canUseProfiles,
            onPick = actions.onPickProfile,
            onDismiss = actions.onDismissProfiles
        )
    }
    content.nameDialog?.let { dialog ->
        ProfileNameDialogView(
            dialog = dialog,
            error = content.nameError,
            busy = content.profileBusy,
            onNameChange = actions.onProfileNameChange,
            onConfirm = actions.onConfirmProfileName,
            onDismiss = actions.onDismissProfileName
        )
    }
    val selected = content.connection.selectedProfile
    if (content.confirmDeleteProfile && selected != null) {
        // Always asks first: the same dialog as deleting a chat or a persona.
        ConfirmDeleteDialog(
            title = stringResource(R.string.api_profile_delete_title, selected.name),
            warning = stringResource(R.string.api_profile_delete_warning),
            message = stringResource(R.string.api_profile_delete_message),
            confirmLabel = stringResource(R.string.api_profile_delete),
            isWorking = content.profileBusy,
            // Not while a reply generates or Connect / Test Message runs, but Cancel always works.
            canConfirm = content.canUseProfiles,
            onConfirm = actions.onConfirmDeleteProfile,
            onDismiss = actions.onDismissDeleteProfile
        )
    }
}

@Composable
private fun ConnectionForm(
    content: ApiConnectionsUiState.Content,
    keyField: TextFieldState,
    actions: ApiConnectionsActions,
    modifier: Modifier = Modifier
) {
    val editable = !content.connecting && !content.profileBusy
    val scroll = rememberScrollState()
    // The banner sits at the top: bring it into view when an attempt fails while scrolled down.
    LaunchedEffect(content.error) {
        if (content.error != null) scroll.animateScrollTo(0)
    }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        content.error?.let { ApiErrorBanner(it) }
        // Only while SillyTavern's Connection Manager is enabled; the rest works without it.
        if (content.connection.profilesAvailable) {
            ProfileSection(
                selected = content.connection.selectedProfile,
                enabled = content.canUseProfiles,
                canSaveSettings = content.canSaveToProfile,
                actions = actions.profile
            )
        }
        Text(stringResource(R.string.api_section_connection), style = MaterialTheme.typography.titleMedium)
        ApiDropdownField(
            label = stringResource(R.string.api_field_api),
            selected = content.api?.let { DropdownChoice(it.id, it.name) },
            choices = content.connection.apis.map { DropdownChoice(it.id, it.name) },
            enabled = editable,
            onSelect = actions.onSelectApi
        )
        SetupFields(content, keyField, actions, editable)
        SwitchRow(
            label = stringResource(R.string.api_auto_connect),
            checked = content.autoConnect,
            enabled = !content.generating,
            onCheckedChange = actions.onAutoConnectChange
        )
        Text(
            text = stringResource(R.string.api_full_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The source or type dropdown and its form, or "Set up {name} in full SillyTavern". */
@Composable
private fun SetupFields(
    content: ApiConnectionsUiState.Content,
    keyField: TextFieldState,
    actions: ApiConnectionsActions,
    editable: Boolean
) {
    val api = content.api
    if (api == null || !api.setUp) {
        FullSillyTavernNote(api?.name.orEmpty(), actions.onOpenFullSillyTavern)
        return
    }
    ApiDropdownField(
        label = stringResource(if (content.isChat) R.string.api_field_source else R.string.api_field_type),
        selected = content.setup?.let { DropdownChoice(it.id, it.name) },
        choices = content.choices.map { DropdownChoice(it.id, it.name) },
        enabled = editable,
        onSelect = actions.onSelectChoice
    )
    val setup = content.setup ?: return
    if (!setup.setUp) {
        FullSillyTavernNote(setup.name, actions.onOpenFullSillyTavern)
        return
    }
    if (setup.key != KeyRule.None) {
        ApiKeyField(
            state = keyField,
            optional = setup.key == KeyRule.Optional,
            savedLabel = setup.keyLabel,
            enabled = editable,
            visible = content.keyVisible,
            onToggleVisible = actions.onToggleKeyVisible
        )
    }
    if (setup.hasAddress) {
        OutlinedTextField(
            value = content.address,
            onValueChange = actions.onAddressChange,
            label = { Text(stringResource(R.string.api_field_address)) },
            placeholder = { Text(stringResource(R.string.api_address_placeholder)) },
            readOnly = !editable,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )
    }
    ModelField(content, setup, editable, actions)
}

@Composable
private fun ModelField(content: ApiConnectionsUiState.Content, setup: ApiSetup, editable: Boolean, actions: ApiConnectionsActions) {
    val label = stringResource(R.string.api_field_model)
    when (setup.modelKind) {
        ModelKind.Text -> OutlinedTextField(
            value = content.model,
            onValueChange = actions.onModelChange,
            label = { Text(label) },
            readOnly = !editable,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        ModelKind.List -> ApiValueRow(
            label = label,
            value = if (content.isCurrent && content.connection.connected) {
                content.model.ifBlank { stringResource(R.string.api_model_none) }
            } else {
                stringResource(R.string.api_model_connect_first)
            },
            onClick = actions.onOpenModels.takeIf { content.canPickModel }
        )
        ModelKind.Server -> ApiValueRow(
            label = label,
            value = if (content.isCurrent && content.connection.connected && content.connection.model != null) {
                content.connection.model
            } else {
                stringResource(R.string.api_model_server_connect_first)
            }
        )
    }
}

@Composable
private fun FullSillyTavernNote(name: String, onOpenFullSillyTavern: () -> Unit) {
    Column {
        Text(
            text = stringResource(R.string.api_set_up_in_full, name),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // A text button: Connect stays the screen's one filled button.
        TextButton(onClick = onOpenFullSillyTavern) { Text(stringResource(R.string.api_open_full)) }
    }
}

/**
 * The status line, Test Message (tonal) and the screen's one filled button, Connect, riding
 * above the keyboard. The line under them says Test Message sends a message that may cost.
 */
@Composable
private fun ConnectBar(content: ApiConnectionsUiState.Content, actions: ApiConnectionsActions) {
    Column(
        modifier = Modifier.fillMaxWidth().imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ApiStatusLine(status = content.status, model = content.connection.model, connecting = content.connecting)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = actions.onTestMessage, enabled = content.canTestMessage, modifier = Modifier.weight(1f)) {
                Text(stringResource(if (content.testing) R.string.api_test_sending else R.string.api_test_message))
            }
            Button(onClick = actions.onConnect, enabled = content.canConnect, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.api_connect))
            }
        }
        // Test Message and the profile menu's New / Save wait until unsaved changes are connected.
        if (content.hasUnsavedChanges && (content.connection.connected || content.connection.profilesAvailable)) {
            Text(
                // Connected: about Test Message; not connected: about the profile menu's New / Save.
                text = stringResource(if (content.connection.connected) R.string.api_test_connect_first else R.string.api_use_connect_first),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = stringResource(R.string.api_test_message_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun previewConnection(source: String = "custom", connected: Boolean = true, bypassed: Boolean = false) = ApiConnection(
    api = "openai", chatSource = source, textType = "koboldcpp", connected = connected, bypassed = bypassed,
    model = "mock-model", autoConnect = true,
    apis = listOf(
        ApiChoice("openai", "Chat Completion", ApiForm.Chat),
        ApiChoice("textgenerationwebui", "Text Completion", ApiForm.Text),
        ApiChoice("koboldhorde", "AI Horde", null)
    ),
    chatSources = listOf(
        ApiSetup("custom", "Custom (OpenAI-compatible)", true, KeyRule.Optional, null, true, "http://192.0.2.1:5001/v1", ModelKind.Text, "mock-model"),
        ApiSetup("openrouter", "OpenRouter", true, KeyRule.Required, "home", modelKind = ModelKind.List),
        ApiSetup("azure_openai", "Azure OpenAI", false)
    ),
    textTypes = listOf(ApiSetup("koboldcpp", "KoboldCpp", true, KeyRule.Optional, null, true, "", ModelKind.Server)),
    profilesAvailable = false, profiles = emptyList(), selectedProfileId = null
)

internal fun previewContent(connection: ApiConnection = previewConnection()): ApiConnectionsUiState.Content {
    val setup = connection.chatSources.first { it.id == connection.chatSource }
    return ApiConnectionsUiState.Content(
        connection = connection,
        api = connection.apis.first(),
        setup = setup,
        choices = connection.chatSources,
        address = setup.address,
        model = setup.model.orEmpty()
    )
}

@Preview(name = "Custom, Not checked · light", showBackground = true)
@Preview(name = "Custom, Not checked · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ApiConnectionsCustomPreview() {
    TravelingTavernTheme {
        ApiConnectionsContent(previewContent(previewConnection(bypassed = true)), TextFieldState(), ApiConnectionsActions())
    }
}

@Preview(name = "OpenRouter, key saved, error", showBackground = true)
@Composable
private fun ApiConnectionsKeyPreview() {
    TravelingTavernTheme {
        ApiConnectionsContent(
            previewContent(previewConnection(source = "openrouter", connected = false)).copy(error = ApiConnectionsError.CheckKey),
            TextFieldState(),
            ApiConnectionsActions()
        )
    }
}

@Preview(name = "Loading", showBackground = true)
@Composable
private fun ApiConnectionsLoadingPreview() {
    TravelingTavernTheme { ApiConnectionsContent(ApiConnectionsUiState.Loading, TextFieldState(), ApiConnectionsActions()) }
}
