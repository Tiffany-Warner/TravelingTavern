package com.tiffles.travelingtavern.ui.lorebooks.components

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookTie
import com.tiffles.travelingtavern.ui.components.CharacterAvatar
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The lorebook detail's Tied to section: a header with Edit, a row of the tied characters (each
 * with a Primary or Additional label) ending in + Tie, and a read-only line for personas
 * ([personaNames], an empty name = the current persona). With no ties, only + Tie shows. Edit and
 * + Tie both call [onEdit]; [enabled] false greys them out.
 */
@Composable
fun TiedToSection(
    ties: List<LorebookTie>,
    personaNames: List<String>,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        TiedToHeader(count = ties.size, onEdit = onEdit, enabled = enabled)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ties.forEach { TiedCharacter(it) }
            TieButton(onTap = onEdit, enabled = enabled)
        }
        if (personaNames.isNotEmpty()) PersonaLine(personaNames)
    }
}

@Composable
private fun TiedToHeader(count: Int, onEdit: () -> Unit, enabled: Boolean) {
    Row(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = if (count == 0) stringResource(R.string.lorebook_tied_to) else stringResource(R.string.lorebook_tied_to_count, count),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        // With nothing tied, + Tie is the one way in.
        if (count > 0) {
            TextButton(onClick = onEdit, enabled = enabled) { Text(stringResource(R.string.lorebook_tied_edit)) }
        }
    }
}

private val ITEM_WIDTH = 72.dp
private val AVATAR_SIZE = 48.dp

/** Avatar, name and label; TalkBack reads it as one item ("Seraphina, Primary"). */
@Composable
private fun TiedCharacter(tie: LorebookTie) {
    val label = stringResource(if (tie.isPrimary) R.string.lorebook_tie_primary else R.string.lorebook_tie_additional)
    val description = "${tie.character.name}, $label"
    Column(
        modifier = Modifier.width(ITEM_WIDTH).clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        CharacterAvatar(imageUrl = tie.character.avatarUrl, name = tie.character.name, size = AVATAR_SIZE)
        Text(
            text = tie.character.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        TieLabel(label, isPrimary = tie.isPrimary)
    }
}

/** Small pill: Primary in the accent container (it's saved in the card), Additional neutral. */
@Composable
private fun TieLabel(text: String, isPrimary: Boolean) {
    Surface(
        shape = CircleShape,
        color = if (isPrimary) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (isPrimary) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun TieButton(onTap: () -> Unit, enabled: Boolean) {
    val description = stringResource(R.string.lorebook_tie_description)
    Column(
        modifier = Modifier
            .width(ITEM_WIDTH)
            .clickable(enabled = enabled, role = Role.Button, onClick = onTap)
            // One button for TalkBack ("Tie to a character"), not a picture plus a word.
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onTap(); true }
                if (!enabled) disabled()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.size(AVATAR_SIZE)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            text = stringResource(R.string.lorebook_tie),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PersonaLine(personaNames: List<String>) {
    val currentPersona = stringResource(R.string.lorebook_current_persona)
    val names = personaNames.joinToString(", ") { it.ifBlank { currentPersona } }
    Text(
        text = if (personaNames.all { it.isBlank() }) stringResource(R.string.lorebook_tied_current_persona)
        else pluralStringResource(R.plurals.lorebook_tied_personas, personaNames.size, names),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp)
    )
}

private val previewTies = listOf(
    LorebookTie(CharacterSummary("Mara.png", "Mara", "", "", null), isPrimary = true),
    LorebookTie(CharacterSummary("Elias.png", "Elias", "", "", null), isPrimary = false)
)

@Preview(name = "Tied to · light", showBackground = true)
@Preview(name = "Tied to · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TiedToSectionPreview() {
    TravelingTavernTheme {
        TiedToSection(ties = previewTies, personaNames = listOf("Quinn"), onEdit = {}, modifier = Modifier.padding(PaddingValues(vertical = 8.dp)))
    }
}

@Preview(name = "Nothing tied", showBackground = true)
@Composable
private fun TiedToSectionEmptyPreview() {
    TravelingTavernTheme {
        TiedToSection(ties = emptyList(), personaNames = emptyList(), onEdit = {})
    }
}
