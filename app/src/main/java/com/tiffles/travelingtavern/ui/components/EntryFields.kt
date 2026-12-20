package com.tiffles.travelingtavern.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R

/**
 * What the entry form shows around its fields. [titleLeading]: a fixed label before the title
 * (a memory's number), not part of what is typed. [contentLabel], [enabledLabel]: the content
 * field's and the On switch's labels; [footer]: a quiet line at the end, or none.
 */
data class EntryFieldsLabels(
    val contentLabel: String,
    val enabledLabel: String,
    val footer: String? = null,
    val titleLeading: (@Composable () -> Unit)? = null
)

/**
 * A lorebook entry's fields: title, keyword chips, content (with its token count when known) and
 * the On switch, in one scrolling column. Shared by the lorebook entry editor and the memory editor.
 * [addedKeywords]: keywords added since the screen opened, kept visible while the field is collapsed.
 */
@Composable
fun EntryFields(
    form: EntryForm,
    onFormChange: (EntryForm) -> Unit,
    keywordEvents: KeywordEvents,
    labels: EntryFieldsLabels,
    addedKeywords: Set<String>,
    tokenCount: Int? = null
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        OutlinedTextField(
            value = form.title,
            onValueChange = { onFormChange(form.copy(title = it)) },
            label = { Text(stringResource(R.string.entry_title)) },
            leadingIcon = labels.titleLeading,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        KeywordChipsField(
            keywords = form.keywords,
            line = form.keywordLine,
            keepVisible = addedKeywords,
            onType = keywordEvents.onType,
            onCommit = keywordEvents.onCommit,
            onRemove = keywordEvents.onRemove,
            onEdit = keywordEvents.onEdit,
            modifier = Modifier.fillMaxWidth()
        )
        LongTextField(
            value = form.content,
            onValueChange = { onFormChange(form.copy(content = it)) },
            label = labels.contentLabel,
            supportingText = tokenCount?.let { count -> { Text(pluralStringResource(R.plurals.entry_tokens, count, count)) } },
            minLines = CONTENT_MIN_LINES,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        ListItem(
            // The height the ListItem before Material 3 1.5 gave this row: 8 dp around the switch's
            // 48 dp touch target, so the row looks the same.
            modifier = Modifier.heightIn(min = 64.dp),
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            trailingContent = { Switch(checked = form.enabled, onCheckedChange = { onFormChange(form.copy(enabled = it)) }) }
        ) {
            Text(labels.enabledLabel)
        }
        labels.footer?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val CONTENT_MIN_LINES = 6
