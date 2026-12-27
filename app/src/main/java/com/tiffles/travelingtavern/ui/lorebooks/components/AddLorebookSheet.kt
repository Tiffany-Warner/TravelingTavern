package com.tiffles.travelingtavern.ui.lorebooks.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookImportFailure
import com.tiffles.travelingtavern.domain.usecase.lorebooks.LorebookNameCheck
import com.tiffles.travelingtavern.ui.components.ChoiceRow
import com.tiffles.travelingtavern.ui.components.FieldLabel
import com.tiffles.travelingtavern.ui.components.ImportFailed
import com.tiffles.travelingtavern.ui.components.ImportRunning
import com.tiffles.travelingtavern.ui.components.ImportSheet
import com.tiffles.travelingtavern.ui.components.SheetOutlinedButton
import com.tiffles.travelingtavern.ui.components.SpokenLabel
import com.tiffles.travelingtavern.ui.lorebooks.AddLorebookStep
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** What [AddLorebookSheet] can do. */
data class AddLorebookEvents(
    val onMakeNew: () -> Unit = {},
    val onChooseFile: () -> Unit = {},
    val onNameChange: (String) -> Unit = {},
    val onImport: () -> Unit = {},
    val onClose: () -> Unit = {}
)

/**
 * The + on Lorebooks: make a new one or import a file, and in its place the name for it and how the import goes.
 * Nothing is open while the file is read. While it imports, a tap outside or a swipe doesn't close it.
 */
@Composable
fun AddLorebookSheet(step: AddLorebookStep?, nameCheck: LorebookNameCheck, events: AddLorebookEvents) {
    if (step == null || step == AddLorebookStep.Opening) return
    ImportSheet(isRunning = step == AddLorebookStep.Importing, onCancel = events.onClose, onDismiss = events.onClose) {
        AddLorebookContent(step, nameCheck, events)
    }
}

/** What [AddLorebookSheet] holds. */
@Composable
fun AddLorebookContent(step: AddLorebookStep, nameCheck: LorebookNameCheck, events: AddLorebookEvents) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(if (step == AddLorebookStep.Choosing) R.string.lorebooks_add_title else R.string.lorebooks_import),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        when (step) {
            AddLorebookStep.Choosing -> ChoosingContent(events)
            is AddLorebookStep.Naming -> NamingContent(step, nameCheck, events)
            is AddLorebookStep.Failed ->
                ImportFailed(stringResource(step.failure.text()), canChoose = true, onChoose = events.onChooseFile, onClose = events.onClose)
            AddLorebookStep.Opening, AddLorebookStep.Importing ->
                ImportRunning(stringResource(R.string.import_card_importing), events.onClose)
        }
    }
}

@Composable
private fun ChoosingContent(events: AddLorebookEvents) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceRow(R.drawable.ic_edit, R.string.add_character_new, R.string.lorebooks_add_new_line, onClick = events.onMakeNew)
        ChoiceRow(R.drawable.ic_upload_file, R.string.lorebooks_import, R.string.lorebooks_import_line, onClick = events.onChooseFile)
    }
}

@Composable
private fun NamingContent(step: AddLorebookStep.Naming, nameCheck: LorebookNameCheck, events: AddLorebookEvents) {
    val label = stringResource(R.string.lorebooks_name)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldLabel(label)
        OutlinedTextField(
            value = step.name,
            onValueChange = events.onNameChange,
            prefix = { SpokenLabel(label) },
            supportingText = nameCheck.text()?.let { { Text(stringResource(it)) } },
            isError = nameCheck == LorebookNameCheck.Taken,
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth()
        )
    }
    Text(
        entriesLine(step.file.entryCount, step.taken),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = events.onImport,
            enabled = nameCheck == LorebookNameCheck.Ok,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.lorebooks_import_action)) }
        SheetOutlinedButton(stringResource(R.string.import_card_cancel), onClick = events.onClose)
    }
}

/** How many entries the file has, and that lorebook [taken] stays when it has the file's name. */
@Composable
private fun entriesLine(count: Int, taken: String?): String {
    val entries = if (count == 0) stringResource(R.string.lorebooks_import_no_entries) else pluralStringResource(R.plurals.lorebooks_entries, count, count)
    return if (taken == null) entries else stringResource(R.string.lorebooks_import_taken, entries, taken)
}

@StringRes
private fun LorebookNameCheck.text(): Int? = when (this) {
    LorebookNameCheck.Ok -> null
    LorebookNameCheck.Empty -> R.string.preset_name_empty
    LorebookNameCheck.Taken -> R.string.lorebooks_name_taken
}

@StringRes
private fun LorebookImportFailure.text(): Int = when (this) {
    LorebookImportFailure.IsCharacter -> R.string.lorebooks_import_is_character
    LorebookImportFailure.IsPicture -> R.string.lorebooks_import_is_picture
    LorebookImportFailure.NotALorebook -> R.string.lorebooks_import_no_lorebook
    LorebookImportFailure.TooBig -> R.string.presets_too_big
    LorebookImportFailure.Unreadable -> R.string.import_card_unreadable
    LorebookImportFailure.NotAdded -> R.string.lorebooks_import_not_added
    LorebookImportFailure.NothingAdded -> R.string.import_card_nothing_added
    LorebookImportFailure.MaybeAdded -> R.string.lorebooks_import_no_answer
}

private fun previewFile(entries: Int) = LorebookFile("Eldoria.json", ByteArray(0), entries, isCardFormat = false)

@Preview(name = "Choosing · light", showBackground = true)
@Preview(name = "Choosing · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChoosingPreview() = SheetPreview(AddLorebookStep.Choosing)

@Preview(name = "Name · light", showBackground = true)
@Preview(name = "Name · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NamingPreview() = SheetPreview(AddLorebookStep.Naming(previewFile(34), "Kingdoms of the North", taken = null))

@Preview(name = "The file's name is taken", showBackground = true)
@Composable
private fun SuggestedPreview() = SheetPreview(AddLorebookStep.Naming(previewFile(51), "Eldoria (2)", taken = "Eldoria"))

@Preview(name = "The typed name is taken", showBackground = true)
@Composable
private fun TakenPreview() = SheetPreview(AddLorebookStep.Naming(previewFile(1), "eldoria", taken = null), LorebookNameCheck.Taken)

@Preview(name = "Importing", showBackground = true)
@Composable
private fun ImportingPreview() = SheetPreview(AddLorebookStep.Importing)

@Preview(name = "Failed · light", showBackground = true)
@Preview(name = "Failed · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FailedPreview() = SheetPreview(AddLorebookStep.Failed(LorebookImportFailure.IsCharacter))

@Composable
private fun SheetPreview(step: AddLorebookStep, nameCheck: LorebookNameCheck = LorebookNameCheck.Ok) {
    TravelingTavernTheme { Surface { AddLorebookContent(step, nameCheck, AddLorebookEvents()) } }
}
