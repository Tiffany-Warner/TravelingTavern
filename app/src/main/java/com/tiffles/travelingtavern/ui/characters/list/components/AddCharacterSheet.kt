package com.tiffles.travelingtavern.ui.characters.list.components

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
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
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.SheetOutlinedButton
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The + on Characters: make a new one or import a card, and in its place how the import goes. While it
 * imports, a tap outside or a swipe doesn't close it; Back and Cancel stop the import.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCharacterSheet(state: AddCharacterState, events: AddCharacterEvents) {
    val importing = state.step == AddCharacterStep.Importing
    ModalBottomSheet(
        onDismissRequest = events.onDismiss,
        sheetState = rememberExpandedSheetState(),
        sheetGesturesEnabled = !importing,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !importing, shouldDismissOnClickOutside = !importing)
    ) {
        BackHandler(enabled = importing, onBack = events.onCancelImport)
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
            AddCharacterStep.Importing -> ImportingContent(events.onCancelImport)
            is AddCharacterStep.ImportFailed -> FailedContent(step.failure, state.canImport, events)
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
private fun ChoiceRow(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    @StringRes line: Int,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), contentDescription = null)
        Column {
            Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(line),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** A locked phone would interrupt the import, so the screen stays on for it. */
@Composable
private fun ImportingContent(onCancel: () -> Unit) {
    Text(
        stringResource(R.string.import_card_importing),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.keepScreenOn().semantics { liveRegion = LiveRegionMode.Polite }
    )
    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    SheetOutlinedButton(stringResource(R.string.import_card_cancel), onClick = onCancel)
}

@Composable
private fun FailedContent(failure: CardImportFailure, canImport: Boolean, events: AddCharacterEvents) {
    ErrorLine(stringResource(failure.textRes()), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    Button(onClick = events.onChooseFile, enabled = canImport, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.import_card_choose))
    }
    SheetOutlinedButton(stringResource(R.string.import_card_close), onClick = events.onDismiss)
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

private const val DISABLED_ALPHA = 0.38f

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

@Preview(name = "Failed · light", showBackground = true)
@Preview(name = "Failed · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FailedPreview() = SheetPreview(AddCharacterState(AddCharacterStep.ImportFailed(CardImportFailure.NoCharacter)))

@Composable
private fun SheetPreview(state: AddCharacterState) {
    TravelingTavernTheme { Surface { AddCharacterSheetContent(state, AddCharacterEvents()) } }
}
