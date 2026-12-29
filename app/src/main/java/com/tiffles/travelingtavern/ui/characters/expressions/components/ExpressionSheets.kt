package com.tiffles.travelingtavern.ui.characters.expressions.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionZip
import com.tiffles.travelingtavern.ui.characters.expressions.ExpressionSheet
import com.tiffles.travelingtavern.ui.characters.expressions.ExpressionsUiState
import com.tiffles.travelingtavern.ui.characters.expressions.ZipProblem
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.ImportFailed
import com.tiffles.travelingtavern.ui.components.ImportSheet
import com.tiffles.travelingtavern.ui.components.ListedPicture
import com.tiffles.travelingtavern.ui.components.PictureOptions
import com.tiffles.travelingtavern.ui.components.PictureSheet
import com.tiffles.travelingtavern.ui.components.PictureSheetTitle
import com.tiffles.travelingtavern.ui.components.SheetOutlinedButton
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The taps in the page's sheets. */
data class ExpressionSheetActions(
    val onDismiss: () -> Unit = {},
    val onChoosePhoto: () -> Unit = {},
    val onBrowseFiles: () -> Unit = {},
    val onLargeShown: (Emotion) -> Unit = {},
    val onChange: (Emotion) -> Unit = {},
    val onRemove: (Emotion) -> Unit = {},
    val onChooseZip: () -> Unit = {},
    val onAddZip: () -> Unit = {},
    val onStopZip: () -> Unit = {}
)

/** The page's one sheet; nothing without one. While pictures of a ZIP file are added, only Stop and Back close it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExpressionSheets(state: ExpressionsUiState, actions: ExpressionSheetActions) {
    val pictures = state.pictures
    when (val sheet = state.sheet) {
        null -> Unit
        is ExpressionSheet.Sources -> PictureSheet(isWorking = false, onDismiss = actions.onDismiss) {
            PictureOptions(isWorking = false, onChoosePhoto = actions.onChoosePhoto, onBrowseFiles = actions.onBrowseFiles)
        }
        is ExpressionSheet.Large -> ModalBottomSheet(onDismissRequest = actions.onDismiss, sheetState = rememberExpandedSheetState()) {
            LargeExpressionContent(sheet, pictures?.get(sheet.emotion)?.url.orEmpty(), state.reads, actions)
        }
        is ExpressionSheet.Zip -> ImportSheet(
            isRunning = sheet.isRunning,
            onCancel = actions.onStopZip,
            onDismiss = if (sheet == ExpressionSheet.ZipLooking) actions.onStopZip else actions.onDismiss
        ) { ZipContent(sheet, pictures?.keys, isListMissing = pictures == null && state.problem != null, actions = actions) }
    }
}

/** The picture at [url], as a still, with what can be done with it. */
@Composable
internal fun LargeExpressionContent(sheet: ExpressionSheet.Large, url: String, reads: Int, actions: ExpressionSheetActions) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        PictureSheetTitle(stringResource(sheet.emotion.nameRes))
        Box(
            Modifier
                .padding(vertical = 8.dp)
                .width(LARGE_WIDTH)
                .aspectRatio(EXPRESSION_RATIO)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .align(Alignment.CenterHorizontally)
        ) { ListedPicture(url, reads, onShown = { actions.onLargeShown(sheet.emotion) }) }
        if (sheet.isMoving) {
            Text(
                stringResource(R.string.expressions_moving),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
            )
        }
        TextRow(stringResource(R.string.expressions_change), MaterialTheme.colorScheme.onSurface) { actions.onChange(sheet.emotion) }
        TextRow(stringResource(R.string.picture_remove), MaterialTheme.colorScheme.error) { actions.onRemove(sheet.emotion) }
    }
}

@Composable
private fun TextRow(label: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) { Text(label, style = MaterialTheme.typography.bodyLarge, color = color) }
}

/**
 * Adding pictures from a ZIP file. [existing]: the emotions that have a picture now, null while that isn't known: nothing can be added
 * then. [isListMissing]: reading them has failed.
 */
@Composable
internal fun ZipContent(sheet: ExpressionSheet.Zip, existing: Set<Emotion>?, actions: ExpressionSheetActions, isListMissing: Boolean = false) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.expressions_add_zip),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        when (sheet) {
            ExpressionSheet.ZipLooking -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                SheetOutlinedButton(stringResource(R.string.import_card_cancel), onClick = actions.onStopZip)
            }
            is ExpressionSheet.ZipFailed ->
                ImportFailed(stringResource(sheet.reason.textRes), canChoose = true, onChoose = actions.onChooseZip, onClose = actions.onDismiss)
            is ExpressionSheet.ZipOpen -> if (sheet.isRunning) ZipRunning(sheet, actions) else ZipQuestion(sheet, existing, isListMissing, actions)
        }
    }
}

/** A locked phone would interrupt it, so the screen stays on. */
@Composable
private fun ZipRunning(sheet: ExpressionSheet.ZipOpen, actions: ExpressionSheetActions) {
    Text(
        stringResource(R.string.expressions_zip_adding, sheet.number, sheet.total),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.keepScreenOn().semantics { liveRegion = LiveRegionMode.Polite }
    )
    LinearProgressIndicator(progress = { sheet.added.size.toFloat() / sheet.total }, modifier = Modifier.fillMaxWidth())
    if (sheet.isOutOfReach) ConnectionLine(stringResource(R.string.expressions_zip_out_of_reach))
    SheetOutlinedButton(stringResource(R.string.expressions_zip_stop), onClick = actions.onStopZip)
}

@Composable
private fun ConnectionLine(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
)

/** Before the first picture is sent, and again when adding them has ended early. */
@Composable
private fun ZipQuestion(sheet: ExpressionSheet.ZipOpen, existing: Set<Emotion>?, isListMissing: Boolean, actions: ExpressionSheetActions) {
    val added = sheet.added.size
    val replaced = sheet.rest.count { it in existing.orEmpty() }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            if (sheet.hasRun) {
                pluralStringResource(R.plurals.expressions_zip_added, added, added, sheet.total)
            } else {
                pluralStringResource(R.plurals.expressions_zip_found, sheet.total, sheet.total)
            },
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        if (sheet.lostConnection) ConnectionLine(stringResource(R.string.expressions_zip_lost))
        if (replaced > 0) Text(pluralStringResource(R.plurals.expressions_zip_replaces, replaced, replaced), style = MaterialTheme.typography.bodyLarge)
    }
    if (isListMissing) ErrorLine(stringResource(R.string.expressions_failed), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (sheet.rest.isNotEmpty()) {
            Button(
                onClick = actions.onAddZip,
                enabled = existing != null,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text(stringResource(if (sheet.hasRun) R.string.expressions_zip_rest else R.string.expressions_zip_add)) }
        }
        SheetOutlinedButton(
            stringResource(if (sheet.hasRun) R.string.import_card_close else R.string.import_card_cancel),
            onClick = actions.onDismiss
        )
    }
}

private val ZipProblem.textRes: Int
    get() = when (this) {
        ZipProblem.NoEmotions -> R.string.expressions_zip_none
        ZipProblem.TooLarge -> R.string.expressions_zip_too_large
        ZipProblem.Unreadable -> R.string.expressions_zip_unreadable
    }

/** The shape of an expression picture, on this page and on the crop screen. */
internal const val EXPRESSION_RATIO = 2f / 3f
private val LARGE_WIDTH = 160.dp

private val previewZip = ExpressionSheet.ZipOpen(ExpressionZip("", mapOf(Emotion.Joy to 0, Emotion.Anger to 1, Emotion.Fear to 2)))

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ZipContentPreview() = TravelingTavernTheme {
    Surface {
        Column {
            ZipContent(previewZip, setOf(Emotion.Joy), ExpressionSheetActions())
            ZipContent(previewZip.copy(isRunning = true, number = 1), emptySet(), ExpressionSheetActions())
            ZipContent(ExpressionSheet.ZipFailed(ZipProblem.NoEmotions), emptySet(), ExpressionSheetActions())
        }
    }
}

@Preview(name = "Large · light", showBackground = true)
@Preview(name = "Large · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LargeExpressionPreview() = TravelingTavernTheme {
    Surface { LargeExpressionContent(ExpressionSheet.Large(Emotion.Joy, isMoving = true), "", 0, ExpressionSheetActions()) }
}
