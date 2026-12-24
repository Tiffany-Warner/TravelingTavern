package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.ui.characters.create.CharacterTextList
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** A card-like row of the form that opens something: [title] over [line], [icon] at the end. */
@Composable
fun FormRow(
    title: String,
    line: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    enabled: Boolean = true
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium, modifier = modifier) {
        Row(
            modifier = Modifier
                .clickable(enabled = enabled, role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                line?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Icon(icon, contentDescription = null)
        }
    }
}

/** Opens [list]'s page; its line says how many hold text. */
@Composable
fun TextListRow(list: CharacterTextList, form: CharacterCard, enabled: Boolean, onOpen: (CharacterTextList) -> Unit) {
    val count = list.textsIn(form).count { !list.isEmpty(it) }
    FormRow(
        title = stringResource(list.title),
        line = if (count == 0) stringResource(R.string.character_list_none) else pluralStringResource(list.count, count, count),
        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        onClick = { onOpen(list) },
        enabled = enabled
    )
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TextListRowPreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val form = CharacterCard(otherGreetings = listOf("One.", "Two."))
                CharacterTextList.entries.forEach { TextListRow(list = it, form = form, enabled = true, onOpen = {}) }
            }
        }
    }
}
