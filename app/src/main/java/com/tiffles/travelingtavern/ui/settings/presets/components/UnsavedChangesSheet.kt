package com.tiffles.travelingtavern.ui.settings.presets.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.SheetOutlinedButton
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.settings.presets.UnsavedSheet
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Before a switch that would replace settings which aren't saved in a preset. [current]: the preset in use, null
 * when it no longer exists. [enabled]: false while nothing can be switched. [generating]: because something is
 * being written.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnsavedChangesSheet(
    sheet: UnsavedSheet,
    current: String?,
    enabled: Boolean,
    generating: Boolean,
    onSaveCopy: () -> Unit,
    onDrop: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        UnsavedChangesContent(sheet, current, enabled, generating, onSaveCopy, onDrop)
    }
}

/** What [UnsavedChangesSheet] holds. */
@Composable
fun UnsavedChangesContent(
    sheet: UnsavedSheet,
    current: String?,
    enabled: Boolean,
    generating: Boolean,
    onSaveCopy: () -> Unit,
    onDrop: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            if (current == null) stringResource(R.string.presets_unsaved_title_none) else stringResource(R.string.presets_unsaved_title, current),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            stringResource(if (current == null) R.string.presets_unsaved_text_none else R.string.presets_unsaved_text, sheet.target),
            style = MaterialTheme.typography.bodyLarge
        )
        if (sheet.copyFailed) ErrorLine(stringResource(R.string.presets_copy_failed))
        if (generating) {
            Text(
                stringResource(R.string.presets_generating),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        Button(
            onClick = onSaveCopy,
            enabled = enabled,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            if (sheet.isSavingCopy) SavingCopySpinner() else Text(stringResource(R.string.presets_save_copy))
        }
        SheetOutlinedButton(stringResource(R.string.presets_drop_changes), onClick = onDrop, enabled = enabled)
    }
}

@Composable
private fun SavingCopySpinner() {
    val saving = stringResource(R.string.presets_saving)
    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp).semantics { contentDescription = saving })
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun UnsavedChangesPreview() {
    TravelingTavernTheme {
        Surface { UnsavedChangesContent(UnsavedSheet("Evening Stories v3", copyFailed = true), "Default", enabled = true, generating = false, onSaveCopy = {}, onDrop = {}) }
    }
}
