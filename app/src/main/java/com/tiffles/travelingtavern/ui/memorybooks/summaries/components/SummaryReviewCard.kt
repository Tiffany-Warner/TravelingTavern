package com.tiffles.travelingtavern.ui.memorybooks.summaries.components

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.components.KeywordChipsField
import com.tiffles.travelingtavern.ui.components.KeywordDraft
import com.tiffles.travelingtavern.ui.components.KeywordEvents
import com.tiffles.travelingtavern.ui.memorybooks.summaries.SummaryDraft
import com.tiffles.travelingtavern.ui.memorybooks.summaries.sourceNoun
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** One summary card's taps and edits. */
class SummaryCardEvents(
    val onTitleChange: (String) -> Unit = {},
    val onContentChange: (String) -> Unit = {},
    val onOpenText: () -> Unit = {},
    val onKeepChange: (Boolean) -> Unit = {},
    val keywords: KeywordEvents = KeywordEvents(onType = { line, _ -> line }, onCommit = {}, onRemove = {}, onEdit = {})
)

/**
 * One summary: [heading], Keep / Write again when [choices], its title, its text (opens full screen),
 * its keywords, and what it was made from, named by its [kind]. Without [choices] Memory Books lists
 * every memory on every card, so they aren't shown.
 */
@Composable
fun SummaryReviewCard(
    heading: String,
    kind: SummaryKind?,
    card: SummaryDraft,
    choices: Boolean,
    enabled: Boolean,
    events: SummaryCardEvents,
    modifier: Modifier = Modifier
) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(heading, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            if (choices) KeepChoice(keep = card.keep, enabled = enabled, onChange = events.onKeepChange)
            TitleField(title = card.title, enabled = enabled, onChange = events.onTitleChange)
            SummaryText(text = card.content, enabled = enabled, onOpen = events.onOpenText)
            KeywordChipsField(
                keywords = card.keywords.keywords,
                line = card.keywords.line,
                keepVisible = card.keywords.added,
                onType = events.keywords.onType,
                onCommit = events.keywords.onCommit,
                onRemove = events.keywords.onRemove,
                onEdit = events.keywords.onEdit,
                modifier = Modifier.fillMaxWidth()
            )
            if (choices && card.sources.isNotEmpty()) Sources(card.sources, kind)
        }
    }
}

@Composable
private fun KeepChoice(keep: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val options = listOf(true to R.string.summary_review_keep, false to R.string.summary_review_write_again)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == keep,
                onClick = { onChange(value) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size)
            ) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun TitleField(title: String, enabled: Boolean, onChange: (String) -> Unit) {
    val empty = title.isBlank()
    OutlinedTextField(
        value = title,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.memory_review_field_title)) },
        enabled = enabled,
        singleLine = true,
        isError = empty,
        supportingText = if (empty) {
            { Text(stringResource(R.string.summary_review_title_empty)) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth()
    )
}

/** The start of the summary in a box like the fields around it; a tap opens all of it to edit. */
@Composable
private fun SummaryText(text: String, enabled: Boolean, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val empty = text.isBlank()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.summary_review_field_summary),
            style = MaterialTheme.typography.labelMedium,
            color = if (empty) colors.error else colors.onSurfaceVariant
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.surfaceContainer,
            border = BorderStroke(1.dp, if (empty) colors.error else colors.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = TEXT_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clickable(
                        enabled = enabled,
                        onClickLabel = stringResource(R.string.summary_review_edit_text),
                        role = Role.Button,
                        onClick = onOpen
                    )
                    .heightIn(min = 56.dp)
                    .padding(16.dp)
            )
        }
        if (empty) {
            Text(stringResource(R.string.summary_review_text_empty), style = MaterialTheme.typography.bodySmall, color = colors.error)
        }
    }
}

/** "Made from 3 memories" (or Arcs …, by the summary's [kind]), which opens to their titles. */
@Composable
private fun Sources(sources: List<String>, kind: SummaryKind?) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val noun = kind.sourceNoun(sources.size)
    val clickLabel = stringResource(if (expanded) R.string.summary_review_hide_sources else R.string.summary_review_show_sources, noun)
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = clickLabel) { expanded = !expanded }
                .heightIn(min = 48.dp)
        ) {
            Text(
                text = stringResource(R.string.make_summary_made_from, sources.size, noun),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = colors.onSurfaceVariant
            )
        }
        if (expanded) {
            sources.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp)) }
        }
    }
}

/** Enough to recognise a summary without one filling the screen. */
private const val TEXT_LINES = 6

@Preview(name = "Summary card · light", showBackground = true, widthDp = 390)
@Preview(name = "Summary card · dark", showBackground = true, widthDp = 390, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SummaryReviewCardPreview() {
    TravelingTavernTheme {
        SummaryReviewCard(
            heading = "Chapter 1 of 2",
            kind = SummaryKind.Chapter,
            card = SummaryDraft(
                index = 0,
                title = "",
                content = "Mara found the keeper waiting with the lamp unlit.",
                keywords = KeywordDraft(keywords = listOf("lighthouse")),
                keep = true,
                sources = listOf("[ARC 001] - The keeper's warning")
            ),
            choices = true,
            enabled = true,
            events = SummaryCardEvents(),
            modifier = Modifier.padding(16.dp)
        )
    }
}
