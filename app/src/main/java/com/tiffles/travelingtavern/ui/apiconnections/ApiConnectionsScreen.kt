package com.tiffles.travelingtavern.ui.apiconnections

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.ApiChoice
import com.tiffles.travelingtavern.domain.model.ApiConnection
import com.tiffles.travelingtavern.domain.model.ApiForm
import com.tiffles.travelingtavern.domain.model.ApiSetup
import com.tiffles.travelingtavern.domain.model.KeyRule
import com.tiffles.travelingtavern.domain.model.ModelKind
import com.tiffles.travelingtavern.ui.apiconnections.components.ApiDropdownField
import com.tiffles.travelingtavern.ui.apiconnections.components.ApiErrorBanner
import com.tiffles.travelingtavern.ui.apiconnections.components.ApiKeyField
import com.tiffles.travelingtavern.ui.apiconnections.components.ApiStatusLine
import com.tiffles.travelingtavern.ui.apiconnections.components.ApiSwitchRow
import com.tiffles.travelingtavern.ui.apiconnections.components.ApiValueRow
import com.tiffles.travelingtavern.ui.apiconnections.components.DropdownChoice
import com.tiffles.travelingtavern.ui.components.ConnectionBanner
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** API connections (1.11), opened from its Settings row. Full-screen: no bottom bar. */
@Composable
fun ApiConnectionsScreen(
    onClose: () -> Unit,
    onOpenServerSettings: () -> Unit,
    viewModel: ApiConnectionsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ApiConnectionsEvent.Close -> onClose()
            }
        }
    }
    // Only whether the field has text reaches the ViewModel's state, never the key.
    LaunchedEffect(viewModel.keyField) {
        snapshotFlow { viewModel.keyField.text.isNotEmpty() }.collect(viewModel::onKeyChanged)
    }
    // The system Back goes the same way as the top bar's: it asks first when something would be lost.
    BackHandler(onBack = viewModel::back)

    ApiConnectionsContent(
        uiState = uiState,
        keyField = viewModel.keyField,
        actions = ApiConnectionsActions(
            onBack = viewModel::back,
            onRetry = viewModel::retry,
            onOpenServerSettings = onOpenServerSettings,
            onSelectApi = viewModel::selectApi,
            onSelectChoice = viewModel::selectChoice,
            onAddressChange = viewModel::setAddress,
            onModelChange = viewModel::setModel,
            onAutoConnectChange = viewModel::setAutoConnect,
            onConnect = viewModel::connect,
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
    val onSelectApi: (String) -> Unit = {},
    val onSelectChoice: (String) -> Unit = {},
    val onAddressChange: (String) -> Unit = {},
    val onModelChange: (String) -> Unit = {},
    val onAutoConnectChange: (Boolean) -> Unit = {},
    val onConnect: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onKeepEditing: () -> Unit = {}
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiConnectionsContent(
    uiState: ApiConnectionsUiState,
    keyField: TextFieldState,
    actions: ApiConnectionsActions,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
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
        bottomBar = { (uiState as? ApiConnectionsUiState.Content)?.let { ConnectBar(it, actions.onConnect) } }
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
                modifier = inner.padding(16.dp)
            )
            is ApiConnectionsUiState.Content -> ConnectionForm(uiState, keyField, actions, inner)
        }
    }
    if ((uiState as? ApiConnectionsUiState.Content)?.showDiscard == true) {
        DiscardDialog(onDiscard = actions.onDiscard, onKeepEditing = actions.onKeepEditing)
    }
}

@Composable
private fun ConnectionForm(
    content: ApiConnectionsUiState.Content,
    keyField: TextFieldState,
    actions: ApiConnectionsActions,
    modifier: Modifier = Modifier
) {
    val editable = !content.connecting
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        content.error?.let { ApiErrorBanner(it) }
        Text(stringResource(R.string.api_section_connection), style = MaterialTheme.typography.titleMedium)
        ApiDropdownField(
            label = stringResource(R.string.api_field_api),
            selected = content.api?.let { DropdownChoice(it.id, it.name) },
            choices = content.connection.apis.map { DropdownChoice(it.id, it.name) },
            enabled = editable,
            onSelect = actions.onSelectApi
        )
        SetupFields(content, keyField, actions, editable)
        ApiSwitchRow(
            label = stringResource(R.string.api_auto_connect),
            checked = content.autoConnect,
            enabled = !content.generating,
            onCheckedChange = actions.onAutoConnectChange
        )
        Text(
            text = stringResource(R.string.api_advanced_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The source or type dropdown and its form, or "Set up {name} in Advanced". */
@Composable
private fun SetupFields(
    content: ApiConnectionsUiState.Content,
    keyField: TextFieldState,
    actions: ApiConnectionsActions,
    editable: Boolean
) {
    val api = content.api
    if (api == null || !api.setUp) {
        AdvancedNote(api?.name.orEmpty())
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
        AdvancedNote(setup.name)
        return
    }
    if (setup.key != KeyRule.None) {
        ApiKeyField(state = keyField, optional = setup.key == KeyRule.Optional, savedLabel = setup.keyLabel, enabled = editable)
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
    ModelField(content, setup, editable, actions.onModelChange)
}

@Composable
private fun ModelField(content: ApiConnectionsUiState.Content, setup: ApiSetup, editable: Boolean, onModelChange: (String) -> Unit) {
    val label = stringResource(R.string.api_field_model)
    when (setup.modelKind) {
        ModelKind.Text -> OutlinedTextField(
            value = content.model,
            onValueChange = onModelChange,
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
            }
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
private fun AdvancedNote(name: String) {
    Text(
        text = stringResource(R.string.api_set_up_in_advanced, name),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** The status line and the screen's one filled button, riding above the keyboard. */
@Composable
private fun ConnectBar(content: ApiConnectionsUiState.Content, onConnect: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ApiStatusLine(status = content.status, model = content.connection.model, connecting = content.connecting)
        Button(onClick = onConnect, enabled = content.canConnect, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.api_connect))
        }
    }
}

@Composable
private fun DiscardDialog(onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(R.string.api_discard_title)) },
        confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(R.string.api_discard)) } },
        dismissButton = { TextButton(onClick = onKeepEditing) { Text(stringResource(R.string.api_keep_editing)) } }
    )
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
