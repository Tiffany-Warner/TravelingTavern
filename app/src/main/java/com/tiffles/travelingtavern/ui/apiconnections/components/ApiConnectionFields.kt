package com.tiffles.travelingtavern.ui.apiconnections.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiStatus
import com.tiffles.travelingtavern.ui.apiconnections.ApiConnectionsError
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** One choice in a dropdown: SillyTavern's id and the name it shows. */
data class DropdownChoice(val id: String, val name: String)

/** A read-only dropdown field (API, source, type): the menu opens under it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiDropdownField(
    label: String,
    selected: DropdownChoice?,
    choices: List<DropdownChoice>,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected?.name.orEmpty(),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled)
        )
        ExposedDropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(choice.name) },
                    onClick = {
                        expanded = false
                        onSelect(choice.id)
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}

/**
 * The API key: never pre-filled, masked unless [visible]. The eye (only while something is typed)
 * shows or masks what's typed; a saved key is never in the field, so it can never be shown. Under
 * it, "Key saved" with the active key's label when SillyTavern has one (never its value). [state]
 * belongs to the ViewModel and is not saveable, so a key never outlives the screen.
 */
@Composable
fun ApiKeyField(
    state: TextFieldState,
    optional: Boolean,
    savedLabel: String?,
    enabled: Boolean,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedSecureTextField(
        state = state,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(stringResource(if (optional) R.string.api_field_key_optional else R.string.api_field_key)) },
        supportingText = savedLabel?.let { label ->
            { Text(if (label.isBlank()) stringResource(R.string.api_key_saved) else stringResource(R.string.api_key_saved_label, label)) }
        },
        trailingIcon = if (state.text.isEmpty()) null else {
            { KeyVisibilityButton(visible = visible, enabled = enabled, onClick = onToggleVisible) }
        },
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done)
    )
}

/** The key field's eye; TalkBack reads "Show key" or "Hide key". */
@Composable
private fun KeyVisibilityButton(visible: Boolean, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            painter = painterResource(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
            contentDescription = stringResource(if (visible) R.string.api_key_hide else R.string.api_key_show)
        )
    }
}

/**
 * A label over a value: the model loaded by the server, or the list model, which opens the list
 * when [onClick] is set (a chevron shows it can).
 */
@Composable
fun ApiValueRow(label: String, value: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        if (onClick != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** SillyTavern's Auto-connect setting as a full-width switch row (the whole row toggles). */
@Composable
fun ApiSwitchRow(label: String, checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** The status line above Connect; "Not checked" adds the hint to use Test Message. */
@Composable
fun ApiStatusLine(status: ApiStatus, model: String?, connecting: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(
            text = statusText(status, model, connecting),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (status == ApiStatus.NotChecked && !connecting) {
            Text(
                text = stringResource(R.string.api_not_checked_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun statusText(status: ApiStatus, model: String?, connecting: Boolean = false): String = when {
    connecting -> stringResource(R.string.api_status_connecting)
    status == ApiStatus.Connected && model != null -> stringResource(R.string.api_status_connected_model, model)
    status == ApiStatus.Connected -> stringResource(R.string.api_status_connected)
    status == ApiStatus.NotChecked && model != null -> stringResource(R.string.api_status_not_checked_model, model)
    status == ApiStatus.NotChecked -> stringResource(R.string.api_status_not_checked)
    else -> stringResource(R.string.api_status_not_connected)
}

/** The inline error banner at the top, announced when it appears. */
@Composable
fun ApiErrorBanner(error: ApiConnectionsError, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Text(
            text = when (error) {
                ApiConnectionsError.CheckKey -> stringResource(R.string.api_error_check_key)
                is ApiConnectionsError.Unreachable -> stringResource(R.string.api_error_unreachable, error.address)
                ApiConnectionsError.KeySaveFailed -> stringResource(R.string.api_error_key_save)
                ApiConnectionsError.ProfileFailed -> stringResource(R.string.api_error_profile)
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ApiConnectionFieldsPreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ApiErrorBanner(ApiConnectionsError.Unreachable("http://192.0.2.1:5001/v1"))
                ApiDropdownField("API", DropdownChoice("openai", "Chat Completion"), emptyList(), enabled = true, onSelect = {})
                ApiKeyField(TextFieldState(), optional = false, savedLabel = "home", enabled = true, visible = false, onToggleVisible = {})
                ApiKeyField(TextFieldState("typed"), optional = true, savedLabel = null, enabled = true, visible = true, onToggleVisible = {})
                ApiValueRow("Model", "mock-model")
                ApiSwitchRow("Auto-connect when SillyTavern starts", checked = true, enabled = true, onCheckedChange = {})
                ApiStatusLine(ApiStatus.NotChecked, "mock-model", connecting = false)
            }
        }
    }
}
