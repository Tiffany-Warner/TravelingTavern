package com.tiffles.travelingtavern.ui.characters.create.draft.components

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPart
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import com.tiffles.travelingtavern.ui.characters.create.components.FieldHeader
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftEvents
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftStep
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftUiState
import com.tiffles.travelingtavern.ui.characters.create.draft.nameRes
import com.tiffles.travelingtavern.ui.characters.create.draft.textRes
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Draft with AI: the idea and the parts to write, and in its place the wait for the answer. While it
 * waits, a tap outside or a swipe doesn't close it, so a long wait isn't lost by accident; Back and Stop do.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DraftSheet(state: DraftUiState, card: CharacterCard, events: DraftEvents) {
    val writing = state.step is DraftStep.Writing
    ModalBottomSheet(
        onDismissRequest = events.onBack,
        sheetState = rememberExpandedSheetState(),
        sheetGesturesEnabled = !writing,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !writing, shouldDismissOnClickOutside = !writing)
    ) {
        BackHandler(enabled = writing, onBack = events.onBack)
        DraftSheetContent(state, card, events)
    }
}

/** What [DraftSheet] holds. */
@Composable
fun DraftSheetContent(state: DraftUiState, card: CharacterCard, events: DraftEvents, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.draft_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        when (val step = state.step) {
            is DraftStep.Writing -> WritingContent(takingLong = step.takingLong, onStop = events.onStop)
            else -> AskingContent(state, (step as? DraftStep.Asking)?.failure, card, events)
        }
    }
}

@Composable
private fun WritingContent(takingLong: Boolean, onStop: () -> Unit) {
    Text(
        stringResource(if (takingLong) R.string.draft_still_writing else R.string.draft_writing),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    Text(
        stringResource(R.string.draft_keep_open),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    OutlinedButton(
        onClick = onStop,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) { Text(stringResource(R.string.draft_stop)) }
}

@Composable
private fun AskingContent(state: DraftUiState, failure: DraftFailure?, card: CharacterCard, events: DraftEvents) {
    IdeaField(state.idea, events.onIdeaChange)
    Column {
        Text(
            stringResource(R.string.draft_what),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 4.dp).semantics { heading() }
        )
        DraftUiState.choicesFor(card).forEach { part ->
            PartRow(part, note = writtenNote(part, card), ticked = part in state.ticked, onTick = { events.onTick(part, it) })
        }
    }
    failure?.let { DraftFailureLine(it, events.onOpenApiConnections) }
    Button(
        onClick = events.onDraft,
        enabled = state.canDraft(card),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) { Text(stringResource(R.string.draft_send)) }
    // The failure already says the same about the connection.
    val saidAbove = state.blocker == DraftBlocker.NotConnected && failure?.cause == DraftFailureCause.NotConnected
    if (state.blocker == null || saidAbove) SendNote() else BlockerLine(state.blocker, events.onOpenApiConnections)
}

@Composable
private fun IdeaField(idea: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val label = stringResource(R.string.draft_idea)
        FieldHeader(label = label, hint = stringResource(R.string.draft_idea_hint), onInfo = {})
        LongTextField(
            value = idea,
            onValueChange = onChange,
            label = label,
            showLabel = false,
            minLines = IDEA_LINES,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** "Already written", or how many greetings there are; null for a part that is empty. */
@Composable
private fun writtenNote(part: DraftPart, card: CharacterCard): String? {
    val written = part.writtenIn(card).size
    return when {
        written == 0 -> null
        part == DraftPart.OtherGreeting -> stringResource(R.string.draft_written_count, written)
        else -> stringResource(R.string.draft_already_written)
    }
}

@Composable
private fun PartRow(part: DraftPart, note: String?, ticked: Boolean, onTick: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = ticked, role = Role.Checkbox, onValueChange = onTick)
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The row handles the tap; the checkbox only shows the state.
        Checkbox(checked = ticked, onCheckedChange = null)
        // With large text the note goes under the name instead of squeezing it.
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(part.nameRes()), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(end = 16.dp))
            note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun SendNote() {
    Text(
        stringResource(R.string.draft_send_note),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Why Draft is off. */
@Composable
private fun BlockerLine(blocker: DraftBlocker, onOpenApiConnections: () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(blocker.textRes()), style = MaterialTheme.typography.bodyMedium)
        if (blocker == DraftBlocker.NotConnected) ApiConnectionsLink(onOpenApiConnections)
    }
}

private const val IDEA_LINES = 3

private val previewCard = CharacterCard(description = "A baker.", otherGreetings = listOf("Rain.", "Snow."))
private val previewState = DraftUiState(
    step = DraftStep.Asking(),
    idea = "A baker who only opens at night.",
    ticked = setOf(DraftPart.FirstMessage, DraftPart.Scenario)
)

@Preview(name = "Asking · light", showBackground = true)
@Preview(name = "Asking · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AskingPreview() {
    TravelingTavernTheme { Surface { DraftSheetContent(previewState, previewCard, DraftEvents()) } }
}

@Preview(name = "No AI", showBackground = true)
@Composable
private fun BlockedPreview() {
    TravelingTavernTheme {
        Surface { DraftSheetContent(previewState.copy(blocker = DraftBlocker.NotConnected), previewCard, DraftEvents()) }
    }
}

@Preview(name = "Failed", showBackground = true)
@Composable
private fun FailedPreview() {
    val failure = DraftFailure(DraftFailureCause.Refused, serviceWords = "maximum context length is 8192 tokens")
    TravelingTavernTheme {
        Surface { DraftSheetContent(previewState.copy(step = DraftStep.Asking(failure)), previewCard, DraftEvents()) }
    }
}

@Preview(name = "Writing", showBackground = true)
@Composable
private fun WritingPreview() {
    TravelingTavernTheme {
        Surface { Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { WritingContent(takingLong = true, onStop = {}) } }
    }
}
