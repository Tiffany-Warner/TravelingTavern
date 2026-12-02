package com.tiffles.travelingtavern.ui.apiconnections.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.apiconnections.ConnectionProfile
import com.tiffles.travelingtavern.ui.apiconnections.ProfileNameDialog
import com.tiffles.travelingtavern.ui.apiconnections.ProfileNameError
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** What the profile section can ask for. */
data class ProfileActions(
    val onOpen: () -> Unit = {},
    val onNew: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onRename: () -> Unit = {},
    val onDelete: () -> Unit = {}
)

/**
 * The Profile row (the selected profile or "None"; a tap opens the list), its ⋮ menu and the one
 * line under it. Save, Rename and Delete need a selected profile; New and Save also need
 * [canSaveSettings] (no unsaved changes on the form).
 */
@Composable
fun ProfileSection(
    selected: ConnectionProfile?,
    enabled: Boolean,
    canSaveSettings: Boolean,
    actions: ProfileActions,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clickable(enabled = enabled, role = Role.Button, onClick = actions.onOpen),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.api_profile), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(selected?.name ?: stringResource(R.string.api_profile_none), style = MaterialTheme.typography.bodyLarge)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ProfileMenu(hasSelection = selected != null, enabled = enabled, canSaveSettings = canSaveSettings, actions = actions)
        }
        Text(
            text = stringResource(R.string.api_profile_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The ⋮ dropdown, anchored under its button (ui-guidelines: Overflow menus). */
@Composable
private fun ProfileMenu(hasSelection: Boolean, enabled: Boolean, canSaveSettings: Boolean, actions: ProfileActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.api_profile_more))
        }
        DropdownMenu(expanded = open && enabled, onDismissRequest = { open = false }) {
            MenuItem(R.string.api_profile_new, enabled = canSaveSettings, onClick = { open = false; actions.onNew() })
            MenuItem(R.string.api_profile_save, enabled = hasSelection && canSaveSettings, onClick = { open = false; actions.onSave() })
            MenuItem(R.string.api_profile_rename, enabled = hasSelection, onClick = { open = false; actions.onRename() })
            MenuItem(R.string.api_profile_delete, enabled = hasSelection, onClick = { open = false; actions.onDelete() })
        }
    }
}

@Composable
private fun MenuItem(label: Int, enabled: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = onClick, enabled = enabled)
}

/** The profile list: "None" first, then SillyTavern's profiles; a tap applies one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSheet(
    profiles: List<ConnectionProfile>,
    selectedId: String?,
    enabled: Boolean,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            ProfileChoice(stringResource(R.string.api_profile_none), selected = selectedId == null, enabled = enabled, onClick = { onPick(null) })
            profiles.sortedBy { it.name.lowercase() }.forEach { profile ->
                ProfileChoice(profile.name, selected = profile.id == selectedId, enabled = enabled, onClick = { onPick(profile.id) })
            }
        }
    }
}

@Composable
private fun ProfileChoice(name: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

/** New / Rename: one name field; the button waits for a usable name. */
@Composable
fun ProfileNameDialogView(
    dialog: ProfileNameDialog,
    error: ProfileNameError?,
    busy: Boolean,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(if (dialog.isRename) R.string.api_profile_rename_title else R.string.api_profile_new_title)) },
        text = {
            OutlinedTextField(
                value = dialog.name,
                onValueChange = onNameChange,
                label = { Text(stringResource(R.string.api_profile_name)) },
                supportingText = error?.let { { Text(nameErrorText(it)) } },
                isError = error != null && error != ProfileNameError.Empty,
                singleLine = true,
                readOnly = busy,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = error == null && !busy) {
                Text(stringResource(if (dialog.isRename) R.string.api_profile_save_name else R.string.api_profile_create))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.api_profile_cancel)) } }
    )
}

@Composable
private fun nameErrorText(error: ProfileNameError): String = stringResource(
    when (error) {
        ProfileNameError.Empty -> R.string.api_profile_name_empty
        ProfileNameError.Taken -> R.string.api_profile_name_taken
        ProfileNameError.Reserved -> R.string.api_profile_name_reserved
    }
)

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProfileSectionPreview() {
    TravelingTavernTheme {
        Surface { ProfileSection(ConnectionProfile("p1", "Mock"), enabled = true, canSaveSettings = true, actions = ProfileActions(), modifier = Modifier.padding(16.dp)) }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProfileSheetPreview() {
    TravelingTavernTheme {
        Surface {
            ProfileSheet(
                profiles = listOf(ConnectionProfile("p1", "Mock"), ConnectionProfile("p2", "Other")),
                selectedId = "p1",
                enabled = true,
                onPick = {},
                onDismiss = {}
            )
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProfileNameDialogPreview() {
    TravelingTavernTheme {
        ProfileNameDialogView(ProfileNameDialog(name = "Mock"), ProfileNameError.Taken, busy = false, onNameChange = {}, onConfirm = {}, onDismiss = {})
    }
}
