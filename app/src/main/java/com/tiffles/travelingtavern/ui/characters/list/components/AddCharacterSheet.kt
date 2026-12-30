package com.tiffles.travelingtavern.ui.characters.list.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportFailure
import com.tiffles.travelingtavern.ui.characters.list.AddCharacterEvents
import com.tiffles.travelingtavern.ui.characters.list.AddCharacterState
import com.tiffles.travelingtavern.ui.characters.list.AddCharacterStep
import com.tiffles.travelingtavern.ui.components.ChoiceRow
import com.tiffles.travelingtavern.ui.components.ImportFailed
import com.tiffles.travelingtavern.ui.components.ImportRunning
import com.tiffles.travelingtavern.ui.components.ImportSheet
import com.tiffles.travelingtavern.ui.components.SheetOutlinedButton
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The + on Characters: make a new one or import a card, and in its place how the import goes. While it
 * imports, a tap outside or a swipe doesn't close it; Back and Cancel stop the import.
 */
@Composable
fun AddCharacterSheet(state: AddCharacterState, events: AddCharacterEvents) {
    val importing = state.step == AddCharacterStep.Importing
    ImportSheet(isRunning = importing, onCancel = events.onCancelImport, onDismiss = events.onDismiss) {
        AddCharacterSheetContent(state, events)
    }
}

/** What [AddCharacterSheet] holds. */
@Composable
fun AddCharacterSheetContent(state: AddCharacterState, events: AddCharacterEvents) {
    val step = state.step ?: return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(if (step == AddCharacterStep.Choosing) R.string.add_character_title else R.string.add_character_import),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        when (step) {
            AddCharacterStep.Choosing -> ChoosingContent(state.canImport, events)
            AddCharacterStep.Importing -> ImportRunning(stringResource(R.string.import_card_importing), events.onCancelImport)
            is AddCharacterStep.ReplacesExpressions -> ReplacesExpressions(step.name, state.canImport, events)
            is AddCharacterStep.ImportFailed -> ImportFailed(
                stringResource(step.failure.textRes()), state.canImport, onChoose = events.onChooseFile, onClose = events.onDismiss
            )
        }
    }
}

@Composable
private fun ChoosingContent(canImport: Boolean, events: AddCharacterEvents) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceRow(R.drawable.ic_edit, R.string.add_character_new, R.string.add_character_new_line, onClick = events.onMakeNew)
        ChoiceRow(
            icon = R.drawable.ic_upload_file,
            label = R.string.add_character_import,
            line = if (canImport) R.string.add_character_import_line else R.string.import_card_reply_running,
            enabled = canImport,
            onClick = events.onChooseFile
        )
    }
}

@Composable
private fun ReplacesExpressions(name: String?, canImport: Boolean, events: AddCharacterEvents) {
    Text(
        if (name == null) stringResource(R.string.import_card_may_replace_expressions)
        else stringResource(R.string.import_card_replaces_expressions, name),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
    Button(
        onClick = events.onImportAnyway,
        enabled = canImport,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) { Text(stringResource(R.string.import_card_anyway)) }
    SheetOutlinedButton(stringResource(R.string.import_card_cancel), onClick = events.onDismiss)
}

@StringRes
private fun CardImportFailure.textRes(): Int = when (this) {
    CardImportFailure.WrongType -> R.string.import_card_wrong_type
    CardImportFailure.TooBig -> R.string.import_card_too_big
    CardImportFailure.Unreadable -> R.string.import_card_unreadable
    CardImportFailure.ReplyRunning -> R.string.import_card_reply_running
    CardImportFailure.NoCharacter -> R.string.import_card_no_character
    CardImportFailure.NothingAdded -> R.string.import_card_nothing_added
    CardImportFailure.MaybeAdded -> R.string.create_character_maybe_saved
}

@Preview(name = "Choosing · light", showBackground = true)
@Preview(name = "Choosing · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChoosingPreview() = SheetPreview(AddCharacterState(AddCharacterStep.Choosing))

@Preview(name = "While a reply is written", showBackground = true)
@Composable
private fun ReplyRunningPreview() = SheetPreview(AddCharacterState(AddCharacterStep.Choosing, canImport = false))

@Preview(name = "Importing", showBackground = true)
@Composable
private fun ImportingPreview() = SheetPreview(AddCharacterState(AddCharacterStep.Importing))

@Preview(name = "Replaces expression pictures", showBackground = true)
@Composable
private fun ReplacesExpressionsPreview() = SheetPreview(AddCharacterState(AddCharacterStep.ReplacesExpressions("content://card", "Mira")))

@Preview(name = "May replace expression pictures", showBackground = true)
@Composable
private fun MayReplaceExpressionsPreview() = SheetPreview(AddCharacterState(AddCharacterStep.ReplacesExpressions("content://card", null)))

@Preview(name = "Failed · light", showBackground = true)
@Preview(name = "Failed · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FailedPreview() = SheetPreview(AddCharacterState(AddCharacterStep.ImportFailed(CardImportFailure.NoCharacter)))

@Composable
private fun SheetPreview(state: AddCharacterState) {
    TravelingTavernTheme { Surface { AddCharacterSheetContent(state, AddCharacterEvents()) } }
}
