package com.tiffles.travelingtavern.ui.components

import android.content.ClipData
import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.LorebookKeywords
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlinx.coroutines.launch

/**
 * The entry editor's keywords: one field with a chip per keyword and a line for typing new ones.
 *
 * The line owns its text, so fast typing is never overwritten by a round trip through the
 * ViewModel. Each edit goes to [onType] (with `pasted` true for a pasted text with a comma), which
 * turns finished keywords into chips and returns the text that stays; the rest is taken off the
 * line's start. [line] is the line's text when the field first shows. Enter or Done calls
 * [onCommit] (or closes the keyboard when the line is empty). Tapping a chip calls [onEdit] and puts
 * its text in the line; its ✕ calls [onRemove]. With any chips, a Copy button next to the label
 * puts them on the clipboard as one line (the text in the line is not copied).
 *
 * The chips open collapsed to two rows with a "+N more" chip; [keepVisible] chips (added since the
 * screen opened) always show.
 */
@Composable
fun KeywordChipsField(
    keywords: List<String>,
    line: String,
    keepVisible: Set<String>,
    onType: (line: String, pasted: Boolean) -> String,
    onCommit: () -> Unit,
    onRemove: (String) -> Unit,
    onEdit: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state = remember { TextFieldState(initialText = line) }
    val focusRequester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        KeywordsLabelRow(focused = focused, keywords = keywords)
        FieldBox(focused) {
            if (keywords.isNotEmpty()) {
                CollapsibleChips(keywords, keepVisible, onRemove) { keyword ->
                    onEdit(keyword)
                    state.setTextAndPlaceCursorAtEnd(keyword)
                    focusRequester.requestFocus()
                }
            }
            KeywordLine(
                state = state,
                onType = onType,
                onCommit = {
                    onCommit()
                    state.clearText()
                },
                modifier = Modifier.focusRequester(focusRequester).onFocusChanged { focused = it.isFocused }
            )
        }
        Text(
            text = stringResource(R.string.entry_keywords_hint),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

/**
 * The "Keywords" label, accent while the line has focus, and with any [keywords] a Copy button at
 * its end. The row is always 48dp tall, so the field doesn't move when the first chip comes or the
 * last goes. Like Chat's Copy, no notice of its own: Android 13+ shows one.
 */
@Composable
private fun KeywordsLabelRow(focused: Boolean, keywords: List<String>) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(
            text = stringResource(R.string.entry_keywords),
            style = MaterialTheme.typography.bodySmall,
            color = if (focused) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (keywords.isNotEmpty()) {
            IconButton(onClick = {
                val text = LorebookKeywords.join(keywords)
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, text))) }
            }) {
                Icon(
                    painter = painterResource(R.drawable.ic_content_copy),
                    contentDescription = stringResource(R.string.entry_keywords_copy),
                    tint = colors.onSurfaceVariant
                )
            }
        }
    }
}

/** What the keyword field reports, handled by the ViewModel (see [KeywordChipsField] and [KeywordDraft]). */
class KeywordEvents(
    val onType: (line: String, pasted: Boolean) -> String,
    val onCommit: () -> Unit,
    val onRemove: (String) -> Unit,
    val onEdit: (String) -> Unit
)

/** The outlined box around the chips and the line; accent and thicker while the line has focus. */
@Composable
private fun FieldBox(focused: Boolean, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().border(
            width = if (focused) 2.dp else 1.dp,
            color = if (focused) colors.primary else colors.outline,
            shape = MaterialTheme.shapes.small
        )
    ) { content() }
}

/** The chips (collapsed when the field opens), with a divider under them. */
@Composable
private fun CollapsibleChips(
    keywords: List<String>,
    keepVisible: Set<String>,
    onRemove: (String) -> Unit,
    onEdit: (String) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ChipRows(
        keywords = keywords,
        keepVisible = keepVisible,
        expanded = expanded,
        onExpandedChange = { expanded = it },
        onEdit = onEdit,
        onRemove = onRemove,
        modifier = Modifier.padding(horizontal = 8.dp)
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 12.dp))
}

/** The line where keywords are typed or pasted, with a + in front and a hint while empty. */
@Composable
private fun KeywordLine(
    state: TextFieldState,
    onType: (line: String, pasted: Boolean) -> String,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnType by rememberUpdatedState(onType)
    val transformation = remember { KeywordInput { line, pasted -> currentOnType(line, pasted) } }
    val addLabel = stringResource(R.string.entry_keywords_add_label)
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp)
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            state = state,
            inputTransformation = transformation,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            lineLimits = TextFieldLineLimits.SingleLine,
            // Keywords are matched as typed, so the keyboard is asked not to correct or capitalise them.
            // Not every keyboard honours it: Gboard can still turn a regex's /i flag into /I.
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done
            ),
            onKeyboardAction = KeyboardActionHandler { performDefault ->
                if (state.text.isBlank()) performDefault() else onCommit()
            },
            decorator = { innerTextField -> LineWithHint(showHint = state.text.isEmpty(), innerTextField) },
            modifier = modifier.weight(1f).semantics { contentDescription = addLabel }
        )
    }
}

/** The line's text, with the "Add keywords" hint behind it while it's empty. */
@Composable
private fun LineWithHint(showHint: Boolean, innerTextField: @Composable () -> Unit) {
    Box {
        if (showHint) {
            Text(
                text = stringResource(R.string.entry_keywords_add),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        innerTextField()
    }
}

/**
 * Sends each user edit of the line to [onType] and takes the finished keywords off the line's start.
 * A paste is a single insertion of more than one character that holds a comma.
 */
private class KeywordInput(private val onType: (line: String, pasted: Boolean) -> String) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        val text = asCharSequence().toString()
        val pasted = changes.changeCount == 1 && changes.getOriginalRange(0).collapsed &&
            changes.getRange(0).let { it.length > 1 && text.substring(it.min, it.max).contains(',') }
        val rest = onType(text, pasted)
        if (rest.length < text.length) delete(0, text.length - rest.length)
    }
}

/**
 * The chips, wrapped into rows. Collapsed, only the keywords that fit in two rows (next to a
 * "+N more" chip) show, plus every [keepVisible] one; expanded, all show with "Show less" at the end.
 * With nothing to hide there is neither.
 */
@Composable
private fun ChipRows(
    keywords: List<String>,
    keepVisible: Set<String>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onEdit: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    SubcomposeLayout(modifier.fillMaxWidth()) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = CHIP_GAP.roundToPx()
        val collapsible = keywords.indices.filterNot { keywords[it] in keepVisible }
        val widths = subcompose(Slot.Measure) {
            collapsible.forEach { MeasureOnly { KeywordChip(keywords[it], onEdit = {}, onRemove = {}) } }
        }.map { it.measure(loose).width }
        // The widest "+N more" chip, so the one shown always fits where it was counted.
        val moreWidth = subcompose(Slot.MoreProbe) {
            MeasureOnly { ToggleChip(pluralStringResource(R.plurals.entry_keywords_more, collapsible.size, collapsible.size), description = null) {} }
        }
            .sumOf { it.measure(loose).width }
        val fitting = fittingInTwoRows(widths, moreWidth, constraints.maxWidth, gap)
        val hidden = collapsible.size - fitting
        val shown = if (expanded || hidden == 0) keywords.indices.toList()
        else (collapsible.take(fitting) + keywords.indices.filter { keywords[it] in keepVisible }).sorted()
        val placeables = subcompose(Slot.Shown) {
            shown.forEach { i -> KeywordChip(keywords[i], onEdit = { onEdit(keywords[i]) }, onRemove = { onRemove(keywords[i]) }) }
            if (hidden > 0) MoreOrLessChip(expanded, hidden, onExpandedChange)
        }.map { it.measure(loose) }
        val positions = flowPositions(placeables.map { it.width }, constraints.maxWidth, gap)
        val rowHeight = placeables.maxOfOrNull { it.height } ?: 0
        val height = (positions.maxOfOrNull { it.second } ?: -1).plus(1) * rowHeight
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { i, placeable ->
                placeable.placeRelative(positions[i].first, positions[i].second * rowHeight)
            }
        }
    }
}

private enum class Slot { Measure, MoreProbe, Shown }

/** A copy composed only to be measured, never placed: kept out of TalkBack and tests. */
@Composable
private fun MeasureOnly(content: @Composable () -> Unit) {
    Box(modifier = Modifier.clearAndSetSemantics {}) { content() }
}

@Composable
private fun MoreOrLessChip(expanded: Boolean, hidden: Int, onExpandedChange: (Boolean) -> Unit) {
    if (expanded) {
        ToggleChip(stringResource(R.string.entry_keywords_less), description = null) { onExpandedChange(false) }
    } else {
        ToggleChip(
            label = pluralStringResource(R.plurals.entry_keywords_more, hidden, hidden),
            description = pluralStringResource(R.plurals.entry_keywords_more_description, hidden, hidden)
        ) { onExpandedChange(true) }
    }
}

/** How many of the chips [widths] fit in two rows: all of them, or as many as fit next to a [moreWidth] chip. */
private fun fittingInTwoRows(widths: List<Int>, moreWidth: Int, maxWidth: Int, gap: Int): Int {
    fun rows(items: List<Int>) = (flowPositions(items, maxWidth, gap).maxOfOrNull { it.second } ?: -1) + 1
    if (rows(widths) <= 2) return widths.size
    return (widths.size - 1 downTo 0).first { rows(widths.take(it) + moreWidth) <= 2 }
}

/** Each item's x and row, filling rows left to right. */
private fun flowPositions(widths: List<Int>, maxWidth: Int, gap: Int): List<Pair<Int, Int>> {
    var row = 0
    var x = 0
    return widths.mapIndexed { i, width ->
        if (i > 0 && x + gap + width > maxWidth) {
            row++
            x = 0
        } else if (i > 0) {
            x += gap
        }
        (x to row).also { x += width }
    }
}

/**
 * A keyword chip: a pill with the keyword (tap: edit) and ✕ (tap: remove). The pill is drawn
 * [PILL_HEIGHT] tall; both tap areas are the full [TOUCH_HEIGHT].
 */
@Composable
private fun KeywordChip(keyword: String, onEdit: () -> Unit, onRemove: () -> Unit) {
    val pillColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(TOUCH_HEIGHT).drawBehind {
            val pill = PILL_HEIGHT.toPx()
            drawRoundRect(
                color = pillColor,
                topLeft = Offset(0f, (size.height - pill) / 2),
                size = Size(size.width, pill),
                cornerRadius = CornerRadius(pill / 2)
            )
        }
    ) {
        ChipLabel(keyword, onEdit, Modifier.weight(1f, fill = false))
        ChipRemoveButton(keyword, onRemove)
    }
}

/** The chip's keyword; a tap puts it back in the line. The ripple stays inside the pill. */
@Composable
private fun ChipLabel(keyword: String, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val editLabel = stringResource(R.string.entry_keyword_edit)
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxHeight()
            .clickable(source, indication = null, onClickLabel = editLabel, role = Role.Button, onClick = onEdit)
    ) {
        Text(
            text = keyword,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .height(PILL_HEIGHT)
                .clip(START_OF_PILL)
                .indication(source, ripple())
                .padding(start = 14.dp, end = 4.dp)
                .wrapContentHeight(Alignment.CenterVertically)
        )
    }
}

/** The chip's ✕, read by TalkBack as "Remove <keyword>". */
@Composable
private fun ChipRemoveButton(keyword: String, onRemove: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val removeLabel = stringResource(R.string.entry_keyword_remove, keyword)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxHeight()
            .width(40.dp)
            .clickable(source, indication = null, role = Role.Button, onClick = onRemove)
            .semantics { contentDescription = removeLabel }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(PILL_HEIGHT).clip(CircleShape).indication(source, ripple())
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** The outlined "+N more" / "Show less" chip; [description] replaces the label for TalkBack. */
@Composable
private fun ToggleChip(label: String, description: String?, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(TOUCH_HEIGHT)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .then(if (description != null) Modifier.clearAndSetSemantics { contentDescription = description } else Modifier)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            modifier = Modifier
                .height(PILL_HEIGHT)
                .clip(CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                .indication(source, ripple())
                .padding(horizontal = 14.dp)
                .wrapContentHeight(Alignment.CenterVertically)
        )
    }
}

private val PILL_HEIGHT = 36.dp
private val TOUCH_HEIGHT = 48.dp
private val CHIP_GAP = 8.dp
private val START_OF_PILL = RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)

@Preview(name = "Keywords · light", showBackground = true, widthDp = 390)
@Preview(name = "Keywords · dark", showBackground = true, widthDp = 390, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun KeywordChipsFieldPreview() {
    TravelingTavernTheme {
        KeywordChipsField(
            keywords = listOf(
                "lantern market", "night market", "lanterns", "old bridge", "smugglers", "tide bells",
                "paper lanterns", "stalls", "/the (old )?bridge/i", "night stalls", "fishmongers"
            ),
            line = "",
            keepVisible = emptySet(),
            onType = { line, _ -> line },
            onCommit = {},
            onRemove = {},
            onEdit = {},
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Preview(name = "Keywords · empty", showBackground = true, widthDp = 390)
@Composable
private fun KeywordChipsFieldEmptyPreview() {
    TravelingTavernTheme {
        KeywordChipsField(
            keywords = emptyList(),
            line = "",
            keepVisible = emptySet(),
            onType = { line, _ -> line },
            onCommit = {},
            onRemove = {},
            onEdit = {},
            modifier = Modifier.padding(16.dp)
        )
    }
}
