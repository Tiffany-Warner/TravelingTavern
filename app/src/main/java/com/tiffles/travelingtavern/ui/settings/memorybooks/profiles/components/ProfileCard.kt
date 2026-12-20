package com.tiffles.travelingtavern.ui.settings.memorybooks.profiles.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileConnection
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.connectionLine
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.promptName
import com.tiffles.travelingtavern.ui.settings.memorybooks.profiles.ProfileAction
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * One profile: its name (with a Default label on the default), "Provider · model" and its memory
 * prompt. A tap opens the editor; ⋮ opens [actions] in a dropdown under it.
 */
@Composable
fun ProfileCard(
    profile: MemoryBooksProfile,
    isDefault: Boolean,
    promptNames: Map<String, String>,
    actions: List<ProfileAction>,
    enabled: Boolean,
    onOpen: () -> Unit,
    onAction: (ProfileAction) -> Unit
) {
    Surface(
        onClick = onOpen,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        profile.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isDefault) DefaultLabel()
                }
                Text(connectionLine(profile), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.mb_profiles_prompt, promptName(profile.prompt, promptNames, profile.oldCustomPrompt)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            CardMenu(profile.name, actions, enabled, onAction)
        }
    }
}

/** Neutral pill: the accent stays for selected states and primary buttons. */
@Composable
private fun DefaultLabel() {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            stringResource(R.string.mb_profiles_default),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun CardMenu(name: String, actions: List<ProfileAction>, enabled: Boolean, onAction: (ProfileAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.mb_profiles_more, name))
        }
        DropdownMenu(expanded = open && enabled, onDismissRequest = { open = false }) {
            actions.forEach { action ->
                val delete = action == ProfileAction.Delete
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(label(action)),
                            color = if (delete) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    onClick = {
                        open = false
                        onAction(action)
                    }
                )
            }
        }
    }
}

@StringRes
private fun label(action: ProfileAction): Int = when (action) {
    ProfileAction.MakeDefault -> R.string.mb_profiles_make_default
    ProfileAction.Duplicate -> R.string.mb_profiles_duplicate
    ProfileAction.Delete -> R.string.mb_profiles_delete
}

@Preview(name = "Profile card · light", showBackground = true)
@Preview(name = "Profile card · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProfileCardPreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileCard(
                    profile = MemoryBooksProfile(
                        1, "k1", "Main", ProfileConnection.Provider("openrouter", "OpenRouter"), "deepseek-chat", 0.7, "comprehensive", false, false, null
                    ),
                    isDefault = true,
                    promptNames = mapOf("comprehensive" to "Comprehensive"),
                    actions = listOf(ProfileAction.Duplicate, ProfileAction.Delete),
                    enabled = true,
                    onOpen = {},
                    onAction = {}
                )
                ProfileCard(
                    profile = MemoryBooksProfile(0, "k0", "Current SillyTavern Settings", ProfileConnection.SameAsSillyTavern, null, null, "summary", true, false, null),
                    isDefault = false,
                    promptNames = mapOf("summary" to "Summary"),
                    actions = listOf(ProfileAction.MakeDefault, ProfileAction.Duplicate),
                    enabled = true,
                    onOpen = {},
                    onAction = {}
                )
            }
        }
    }
}
