package com.tiffles.travelingtavern.ui.characters.create.draft.components

import android.content.ClipData
import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPart
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftedText
import com.tiffles.travelingtavern.ui.characters.create.components.ErrorLine
import com.tiffles.travelingtavern.ui.characters.create.components.FormBottomBar
import com.tiffles.travelingtavern.ui.characters.create.components.TokenCountText
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftEvents
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftQuestion
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftStep
import com.tiffles.travelingtavern.ui.characters.create.draft.nameRes
import com.tiffles.travelingtavern.ui.characters.create.draft.shown
import com.tiffles.travelingtavern.ui.characters.create.draft.titleRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlinx.coroutines.launch

/**
 * What the AI wrote, in place of the form: the parts to choose from, or all of it as one text when it
 * can't be split. [card] is the form's; [counts] are tokens by text.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DraftResultPage(
    result: DraftStep.Result,
    card: CharacterCard,
    counts: Map<String, Int>,
    events: DraftEvents,
    modifier: Modifier = Modifier
) {
    val title = if (result is DraftStep.Choosing) R.string.draft_choose_title else R.string.draft_raw_title
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title)) },
                navigationIcon = {
                    IconButton(onClick = events.onBack) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.draft_close))
                    }
                },
                actions = {
                    IconButton(onClick = { events.onAsk(DraftQuestion.WriteAgain) }) {
                        Icon(painterResource(R.drawable.ic_refresh), contentDescription = stringResource(R.string.draft_try_again))
                    }
                }
            )
        },
        bottomBar = {
            when (result) {
                is DraftStep.Choosing -> UseBar(result, events.onUse)
                is DraftStep.Raw -> CopyBar(result.text)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.padding(innerPadding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            result.failure?.let { DraftFailureLine(it, events.onOpenApiConnections) }
            if (result.cutOff) ErrorLine(stringResource(R.string.draft_cut_off_banner))
            when (result) {
                is DraftStep.Choosing -> ChoosingContent(result, card, counts, events)
                is DraftStep.Raw -> RawContent(result.text)
            }
        }
    }
}

@Composable
private fun ChoosingContent(result: DraftStep.Choosing, card: CharacterCard, counts: Map<String, Int>, events: DraftEvents) {
    QuietText(stringResource(R.string.draft_choose_intro))
    result.texts.forEachIndexed { index, text ->
        DraftCard(
            text = text,
            on = index in result.kept,
            replaces = text.replacesIn(card),
            tokens = counts[text.text],
            onToggle = { events.onKeep(index, it) }
        )
    }
    if (result.missing.isNotEmpty()) {
        val names = result.missing.map { stringResource(it.nameRes()) }
        QuietText(stringResource(R.string.draft_missing, names.joinToString()))
    }
}

@Composable
private fun DraftCard(text: DraftedText, on: Boolean, replaces: Boolean, tokens: Int?, onToggle: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = on, role = Role.Checkbox, onValueChange = onToggle)
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The row handles the tap; the checkbox only shows the state.
                Checkbox(checked = on, onCheckedChange = null)
                Text(stringResource(text.titleRes()), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                tokens?.let { TokenCountText(it) }
            }
            if (replaces) QuietText(stringResource(R.string.draft_replaces))
            if (text.isCutOff) QuietText(stringResource(R.string.draft_cut_off))
            Text(text.shown, style = MaterialTheme.typography.bodyLarge, color = if (on) colors.onSurface else colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun RawContent(text: String) {
    QuietText(stringResource(R.string.draft_raw_intro))
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        SelectionContainer { Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp)) }
    }
}

@Composable
private fun UseBar(result: DraftStep.Choosing, onUse: () -> Unit) {
    val on = result.kept.size
    val label = when {
        on == 0 -> stringResource(R.string.draft_keep_none)
        on == result.texts.size && on > 1 -> stringResource(R.string.draft_use_all, on)
        else -> stringResource(R.string.draft_use, on)
    }
    FormBottomBar { Button(onClick = onUse, modifier = Modifier.fillMaxWidth()) { Text(label) } }
}

/** Like Chat's Copy, no notice of its own: Android 13+ shows one. */
@Composable
private fun CopyBar(text: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    FormBottomBar {
        Button(
            onClick = { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, text))) } },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.draft_copy_all)) }
    }
}

@Composable
private fun QuietText(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Preview(name = "Choosing · light", showBackground = true)
@Preview(name = "Choosing · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChoosingPreview() {
    val description = DraftedText(DraftPart.Description, "{{char}} runs the only bakery in town that opens at midnight.")
    val firstMessage = DraftedText(DraftPart.FirstMessage, "*The bell over the door rings.* \"We're open,\" {{char}} says. Sit. I", isCutOff = true)
    TravelingTavernTheme {
        DraftResultPage(
            result = DraftStep.Choosing(listOf(description, firstMessage), missing = listOf(DraftPart.Scenario), cutOff = true),
            card = CharacterCard(description = "A baker."),
            counts = mapOf(description.text to 14),
            events = DraftEvents()
        )
    }
}

@Preview(name = "Raw", showBackground = true)
@Composable
private fun RawPreview() {
    TravelingTavernTheme {
        DraftResultPage(DraftStep.Raw("{{char}} runs a bakery."), card = CharacterCard(), counts = emptyMap(), events = DraftEvents())
    }
}
