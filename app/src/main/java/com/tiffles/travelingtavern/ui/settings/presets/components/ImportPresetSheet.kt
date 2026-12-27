package com.tiffles.travelingtavern.ui.settings.presets.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.presets.PresetFile
import com.tiffles.travelingtavern.domain.model.presets.PresetImportFailure
import com.tiffles.travelingtavern.domain.model.presets.PresetNameError
import com.tiffles.travelingtavern.domain.model.presets.PresetRules
import com.tiffles.travelingtavern.domain.model.presets.RuleChange
import com.tiffles.travelingtavern.domain.model.presets.RuleEffect
import com.tiffles.travelingtavern.domain.model.presets.TextRule
import com.tiffles.travelingtavern.ui.components.ImportFailed
import com.tiffles.travelingtavern.ui.components.ImportRunning
import com.tiffles.travelingtavern.ui.components.ImportSheet
import com.tiffles.travelingtavern.ui.components.SheetOutlinedButton
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.settings.presets.ImportStep
import com.tiffles.travelingtavern.ui.settings.presets.PresetsUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** What the import's sheet can do. */
data class ImportEvents(
    val onNameChange: (String) -> Unit = {},
    val onUseRulesChange: (Boolean) -> Unit = {},
    val onSeeRules: () -> Unit = {},
    val onAdd: (use: Boolean) -> Unit = {},
    val onChooseFile: () -> Unit = {},
    val onClose: () -> Unit = {}
)

/** The sheet over Presets while a file is imported: its name and rules, then how it goes. Nothing is open while the file is read. */
@Composable
fun ImportPresetSheet(content: PresetsUiState.Content, events: ImportEvents) {
    val step = content.importing?.takeIf { it != ImportStep.Opening } ?: return
    ImportSheet(isRunning = step == ImportStep.Adding, onCancel = events.onClose, onDismiss = events.onClose) {
        ImportPresetContent(step, content.importNameError, content.canAdd, content.generating, events)
    }
}

/** What [ImportPresetSheet] holds. [generating]: nothing can be added, because something is being written. */
@Composable
fun ImportPresetContent(step: ImportStep, nameError: PresetNameError?, canAdd: Boolean, generating: Boolean, events: ImportEvents) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(if (step is ImportStep.Naming) R.string.presets_add_title else R.string.presets_import),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        when (step) {
            is ImportStep.Naming -> NamingContent(step, nameError, canAdd, generating, events)
            is ImportStep.Failed -> {
                ImportFailed(stringResource(step.failure.text()), !generating, onChoose = events.onChooseFile, onClose = events.onClose)
                if (generating && step.failure != PresetImportFailure.Generating) GeneratingText()
            }
            ImportStep.Opening, ImportStep.Adding -> ImportRunning(stringResource(R.string.presets_adding), events.onClose)
        }
    }
}

@Composable
private fun NamingContent(step: ImportStep.Naming, nameError: PresetNameError?, canAdd: Boolean, generating: Boolean, events: ImportEvents) {
    OutlinedTextField(
        value = step.name,
        onValueChange = events.onNameChange,
        label = { Text(stringResource(R.string.name_dialog_name)) },
        supportingText = nameError?.let { { Text(stringResource(it.text())) } },
        isError = nameError != null && nameError != PresetNameError.Empty,
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    )
    Text(stringResource(R.string.presets_add_same), style = MaterialTheme.typography.bodyLarge)
    if (step.file.rules.rules.isNotEmpty()) RulesCard(step.file.rules, step.useRules, events)
    if (generating) GeneratingText()
    Button(
        onClick = { events.onAdd(true) },
        enabled = canAdd,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) { Text(stringResource(R.string.presets_add_and_use)) }
    SheetOutlinedButton(stringResource(R.string.presets_only_add), onClick = { events.onAdd(false) }, enabled = canAdd)
}

@Composable
private fun RulesCard(rules: PresetRules, useRules: Boolean, events: ImportEvents) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            SwitchRow(
                label = stringResource(R.string.presets_use_rules),
                checked = useRules,
                onCheckedChange = events.onUseRulesChange,
                supporting = rulesLine(rules)
            )
            TextButton(onClick = events.onSeeRules, contentPadding = PaddingValues(0.dp), modifier = Modifier.heightIn(min = 48.dp)) {
                Text(pluralStringResource(R.plurals.presets_see_rules, rules.rules.size, rules.rules.size))
            }
        }
    }
}

/** How many there are, and how many of them rewrite saved messages. */
@Composable
private fun rulesLine(rules: PresetRules): String {
    val count = rules.rules.size
    val all = pluralStringResource(R.plurals.presets_comes_with_rules, count, count)
    val saving = rules.savingCount
    return when {
        saving == 0 -> all
        count == 1 -> all + " " + stringResource(R.string.presets_only_rule_saving)
        else -> all + " " + pluralStringResource(R.plurals.presets_rules_saving, saving, saving)
    }
}

@Composable
private fun GeneratingText() {
    Text(
        stringResource(R.string.presets_generating),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@StringRes
internal fun PresetNameError.text(): Int = when (this) {
    PresetNameError.Empty -> R.string.preset_name_empty
    PresetNameError.Taken -> R.string.preset_name_taken
    PresetNameError.OnlyCaseOrAccents -> R.string.preset_name_same
}

@StringRes
private fun PresetImportFailure.text(): Int = when (this) {
    PresetImportFailure.NotAPreset -> R.string.presets_not_a_preset
    PresetImportFailure.ForTextCompletion -> R.string.presets_for_text_completion
    PresetImportFailure.IsCharacter -> R.string.presets_is_character
    PresetImportFailure.TooBig -> R.string.presets_too_big
    PresetImportFailure.Unreadable -> R.string.import_card_unreadable
    PresetImportFailure.Generating -> R.string.presets_generating
    PresetImportFailure.NotAdded -> R.string.presets_not_added
    PresetImportFailure.NothingAdded -> R.string.import_card_nothing_added
    PresetImportFailure.MaybeAdded -> R.string.presets_no_answer
}

private val previewStep = ImportStep.Naming(
    PresetFile("Evening Stories v3.json", ByteArray(0), PresetRules(List(4) { TextRule("Hide status", RuleChange.Removes, emptyList(), if (it == 0) RuleEffect.Saved else RuleEffect.Shown) })),
    name = "Evening Stories v3"
)

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NamingPreview() = SheetPreview(previewStep)

@Preview(name = "Name taken", showBackground = true)
@Composable
private fun TakenPreview() = SheetPreview(previewStep, PresetNameError.Taken)

@Preview(name = "Adding", showBackground = true)
@Composable
private fun AddingPreview() = SheetPreview(ImportStep.Adding)

@Preview(name = "Failed", showBackground = true)
@Composable
private fun FailedPreview() = SheetPreview(ImportStep.Failed(PresetImportFailure.NotAPreset))

@Composable
private fun SheetPreview(step: ImportStep, nameError: PresetNameError? = null) {
    TravelingTavernTheme { Surface { ImportPresetContent(step, nameError, canAdd = nameError == null, generating = false, ImportEvents()) } }
}
