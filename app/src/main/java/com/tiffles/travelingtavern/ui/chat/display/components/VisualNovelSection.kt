package com.tiffles.travelingtavern.ui.chat.display.components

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.ui.chat.display.ExpressionCount
import com.tiffles.travelingtavern.ui.components.SettingsCard
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.components.settingsCardTitleStyle
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The taps on [VisualNovelSection]. */
data class VisualNovelSectionActions(
    val onTurn: (Boolean) -> Unit = {},
    val onOpenLook: () -> Unit = {},
    val onOpenExpressions: () -> Unit = {}
)

/** Visual novel mode: its switch, and under it what only shows in it, which can be changed while it's off too. [settings]: null until they are read. */
@Composable
fun VisualNovelSection(settings: VisualNovelSettings?, characterName: String, pictures: ExpressionCount, actions: VisualNovelSectionActions) {
    SettingsCard(title = null) {
        SwitchRow(
            label = stringResource(R.string.visual_novel_title),
            supporting = if (characterName.isEmpty()) stringResource(R.string.visual_novel_line) else stringResource(R.string.visual_novel_line_name, characterName),
            checked = settings?.isOn == true,
            enabled = settings != null,
            onCheckedChange = actions.onTurn,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            labelStyle = settingsCardTitleStyle
        )
        HorizontalDivider()
        Text(
            text = stringResource(R.string.visual_novel_only_on),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
        )
        OpenRow(stringResource(R.string.visual_novel_look), settings?.line(), actions.onOpenLook)
        if (characterName.isNotEmpty()) {
            OpenRow(stringResource(R.string.visual_novel_expressions, characterName), pictures.line(characterName), actions.onOpenExpressions)
        }
    }
}

@Composable
private fun VisualNovelSettings.line(): String =
    stringResource(R.string.visual_novel_look_line, stringResource(messages.labelRes()), stringResource(room.labelRes()))

@Composable
private fun ExpressionCount.line(name: String): String? = when (this) {
    ExpressionCount.Loading -> null
    ExpressionCount.Failed -> stringResource(R.string.visual_novel_expressions_failed)
    is ExpressionCount.Added -> if (count == 0) {
        stringResource(R.string.visual_novel_expressions_none, name)
    } else {
        stringResource(R.string.visual_novel_expressions_count, count, Emotion.entries.size)
    }
}

/** A row that opens a page, with what is chosen there in [line]. */
@Composable
private fun OpenRow(label: String, line: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            line?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VisualNovelSectionPreview() = TravelingTavernTheme {
    Surface {
        VisualNovelSection(VisualNovelSettings(isOn = true), "Ivy", ExpressionCount.Added(0), VisualNovelSectionActions())
    }
}
