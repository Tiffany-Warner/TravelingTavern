package com.tiffles.travelingtavern.ui.connect

import android.Manifest
import android.annotation.SuppressLint
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import com.tiffles.travelingtavern.ui.components.AppLogo
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.components.rememberLocalNetworkRequest
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlinx.coroutines.flow.drop

@Composable
fun ConnectScreen(
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ConnectViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val localNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.onLocalNetworkAnswered()
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ConnectEvent.Saved -> onSaved()
                // Sent on Android 17 and later only, where the permission exists.
                ConnectEvent.AskForLocalNetwork -> @SuppressLint("InlinedApi") localNetwork.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            }
        }
    }

    ConnectContent(
        uiState = uiState,
        onUrlChange = viewModel::onUrlChange,
        onLoginEnabledChange = viewModel::onLoginEnabledChange,
        onUsernameChange = viewModel::onUsernameChange,
        onPasswordChange = viewModel::onPasswordChange,
        onConnect = viewModel::connect,
        modifier = modifier
    )
}

@Composable
fun ConnectContent(
    uiState: ConnectUiState,
    onUrlChange: (String) -> Unit,
    onLoginEnabledChange: (Boolean) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val editable = !uiState.isConnecting
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(24.dp))
            ConnectHeader()
            Spacer(modifier = Modifier.height(32.dp))
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ServerUrlField(
                    url = uiState.url,
                    enabled = editable,
                    isLastField = !uiState.loginEnabled,
                    onUrlChange = onUrlChange,
                    onDone = onConnect
                )
                SwitchRow(
                    label = stringResource(R.string.connect_requires_auth),
                    checked = uiState.loginEnabled,
                    onCheckedChange = onLoginEnabledChange,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)),
                    enabled = editable
                )
                if (uiState.loginEnabled) {
                    LoginFields(
                        username = uiState.username,
                        password = uiState.password,
                        passwordHint = passwordHint(uiState),
                        enabled = editable,
                        onUsernameChange = onUsernameChange,
                        onPasswordChange = onPasswordChange,
                        onDone = onConnect
                    )
                }
                (uiState.status as? ConnectStatus.Failed)?.let { ConnectError(result = it.result, onAllowed = onConnect) }
            }
            Spacer(modifier = Modifier.height(24.dp))
            ConnectAction(isConnecting = uiState.isConnecting, enabled = uiState.canConnect, onConnect = onConnect)
        }
    }
}

@Composable
private fun ConnectHeader() {
    AppLogo()
    Spacer(modifier = Modifier.height(24.dp))
    Text(
        text = stringResource(R.string.connect_title),
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.connect_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun ServerUrlField(
    url: String,
    enabled: Boolean,
    isLastField: Boolean,
    onUrlChange: (String) -> Unit,
    onDone: () -> Unit
) {
    OutlinedTextField(
        value = url,
        onValueChange = onUrlChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(stringResource(R.string.connect_url_label)) },
        placeholder = { Text(stringResource(R.string.connect_url_placeholder)) },
        supportingText = { Text(stringResource(R.string.connect_url_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            imeAction = if (isLastField) ImeAction.Done else ImeAction.Next
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() })
    )
}

@Composable
private fun LoginFields(
    username: String,
    password: String,
    passwordHint: String?,
    enabled: Boolean,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onDone: () -> Unit
) {
    OutlinedTextField(
        value = username,
        onValueChange = onUsernameChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(stringResource(R.string.connect_username)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
    )
    PasswordField(
        password = password,
        hint = passwordHint,
        enabled = enabled,
        onPasswordChange = onPasswordChange,
        onDone = onDone
    )
}

/** Changing the server: whether an empty password field keeps the saved password. */
@Composable
private fun passwordHint(uiState: ConnectUiState): String? = when {
    uiState.keepsSavedPassword -> stringResource(R.string.connect_password_keep)
    uiState.savedPasswordNeedsRetyping -> stringResource(R.string.connect_password_retype)
    else -> null
}

/**
 * The password field. The secure field keeps its own text state, seeded from [password]; each
 * edit after that goes to [onPasswordChange] (only typing changes the password, so the two
 * can't drift apart). Hidden obfuscation masks every character at once, as before.
 */
@Composable
private fun PasswordField(
    password: String,
    hint: String?,
    enabled: Boolean,
    onPasswordChange: (String) -> Unit,
    onDone: () -> Unit
) {
    val state = rememberTextFieldState(initialText = password)
    val onChange by rememberUpdatedState(onPasswordChange)
    LaunchedEffect(state) {
        // drop(1): the seeded value isn't an edit (an edit also clears the last connect result).
        snapshotFlow { state.text.toString() }.drop(1).collect { onChange(it) }
    }
    OutlinedSecureTextField(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(stringResource(R.string.connect_password)) },
        supportingText = hint?.let { { Text(it) } },
        textObfuscationMode = TextObfuscationMode.Hidden,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        onKeyboardAction = { onDone() }
    )
}

/** Inline error for a failed attempt, announced by screen readers when it appears. [onAllowed]: the local network was allowed from it. */
@Composable
private fun ConnectError(result: ConnectionResult, onAllowed: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(text = result.message(), style = MaterialTheme.typography.bodyMedium)
            if (result is ConnectionResult.LocalNetworkBlocked) {
                TextButton(
                    onClick = rememberLocalNetworkRequest(onAllowed),
                    modifier = Modifier.align(Alignment.End),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)
                ) {
                    Text(stringResource(R.string.local_network_allow))
                }
            }
        }
    }
}

@Composable
private fun ConnectionResult.message(): String = when (this) {
    // Success never shows: it saves and leaves the screen.
    ConnectionResult.Success, ConnectionResult.Unreachable -> stringResource(R.string.connect_result_unreachable)
    ConnectionResult.LocalNetworkBlocked -> stringResource(R.string.local_network_blocked)
    ConnectionResult.AuthRequired -> stringResource(R.string.connect_result_auth_required)
    ConnectionResult.AuthFailed -> stringResource(R.string.connect_result_auth_failed)
    ConnectionResult.NotSillyTavern -> stringResource(R.string.connect_result_not_sillytavern)
    ConnectionResult.Refused -> stringResource(R.string.connect_result_refused)
    is ConnectionResult.ServerError -> stringResource(R.string.connect_result_server_error, code)
    is ConnectionResult.Moved -> stringResource(R.string.connect_result_moved, baseUrl)
    ConnectionResult.InvalidUrl -> stringResource(R.string.connect_result_invalid_url)
    ConnectionResult.TooManyAttempts -> stringResource(R.string.connect_result_too_many_attempts)
}

/** The full-width Connect button, or a spinner with "Connecting…" below it while connecting. */
@Composable
private fun ConnectAction(isConnecting: Boolean, enabled: Boolean, onConnect: () -> Unit) {
    // Same height either way, so nothing below jumps when the spinner replaces the button.
    Box(modifier = Modifier.fillMaxWidth().heightIn(min = ACTION_HEIGHT), contentAlignment = Alignment.Center) {
        if (isConnecting) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                Text(
                    text = stringResource(R.string.connect_connecting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Button(onClick = onConnect, enabled = enabled, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(stringResource(R.string.connect_action), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

private val ACTION_HEIGHT = 80.dp

private val previewActions: @Composable (ConnectUiState) -> Unit = { state ->
    TravelingTavernTheme {
        ConnectContent(
            uiState = state,
            onUrlChange = {}, onLoginEnabledChange = {}, onUsernameChange = {}, onPasswordChange = {}, onConnect = {}
        )
    }
}

@Preview(name = "Empty · light", showBackground = true)
@Preview(name = "Empty · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ConnectContentEmptyPreview() = previewActions(ConnectUiState())

@Preview(name = "Authentication + error", showBackground = true)
@Composable
private fun ConnectContentErrorPreview() = previewActions(
    ConnectUiState(
        url = "http://192.0.2.1:8000",
        loginEnabled = true,
        username = "user",
        password = "pass",
        status = ConnectStatus.Failed(ConnectionResult.AuthFailed)
    )
)

@Preview(name = "Local network refused", showBackground = true)
@Composable
private fun ConnectContentLocalNetworkPreview() = previewActions(
    ConnectUiState(url = "http://192.0.2.1:8000", status = ConnectStatus.Failed(ConnectionResult.LocalNetworkBlocked))
)

@Preview(name = "Connecting", showBackground = true)
@Composable
private fun ConnectContentConnectingPreview() =
    previewActions(ConnectUiState(url = "desktop.tail1234.ts.net:8000", status = ConnectStatus.Connecting))

@Preview(name = "Change server, saved password kept", showBackground = true)
@Composable
private fun ConnectContentChangeServerPreview() = previewActions(
    ConnectUiState(
        url = "http://192.0.2.1:8000",
        loginEnabled = true,
        username = "user",
        savedPasswordServer = "http://192.0.2.1:8000",
        savedPasswordUsername = "user"
    )
)
