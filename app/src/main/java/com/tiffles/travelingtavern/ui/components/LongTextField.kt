package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.maxTextLength
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A multi-line editor field that grows with its text, for long texts in a scrolling screen
 * (descriptions, first messages, lorebook entries).
 *
 * Built on the state-based text field, which keeps the cursor in view whenever it moves or the
 * text's layout changes. The value-based field brings into view only the cursor it had when it
 * gained focus (the start of the text on the first tap), so the screen jumped to the field's top.
 * The keyboard opening after a tap can still leave the tapped line under it, so once the keyboard
 * has finished opening the field brings its cursor into view again.
 *
 * [value] stays the source of truth for the screen: edits go out through [onValueChange] (from a
 * snapshot observer, so at most a frame after the keystroke), and a [value] that changes from
 * outside (a load) replaces the text. The text is not saved across process death: the screen's
 * ViewModel reloads it, as with the other fields.
 *
 * Without [showLabel] the screen shows its own label above the field, and [label] is only read out. [focusedActions] sits under the
 * field while it (or one of the actions) has the focus and the text can be edited; what it passes to
 * its `insert` goes in at the cursor, in place of any selected text; nothing does when that makes the text too long. With
 * [keepsActions] they always show, also without the focus or while the text can only be read. With [maxLength] the field takes no more
 * than that: what is typed or pasted is cut off where it is full, and the text around it stays.
 */
@Composable
fun LongTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    minLines: Int,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    supportingText: (@Composable () -> Unit)? = null,
    showLabel: Boolean = true,
    placeholder: String? = null,
    maxLength: Int? = null,
    focusedActions: (@Composable (insert: (String) -> Unit) -> Unit)? = null,
    keepsActions: Boolean = false
) {
    val state = rememberSyncedState(value, onValueChange)
    val cursorKeeper = remember { CursorKeeper(state) }
    var focused by remember { mutableStateOf(false) }
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    val textTop = with(density) {
        ((if (showLabel) OUTLINED_TOP_INSET else 0.dp) + OutlinedTextFieldDefaults.contentPadding().calculateTopPadding()).toPx()
    }
    LaunchedEffect(focused) {
        if (focused) cursorKeeper.keepInViewAfterKeyboardOpens(ime, imeTarget, density, textTop)
    }
    var groupFocused by remember { mutableStateOf(false) }
    Column(modifier = modifier.onFocusChanged { groupFocused = it.hasFocus }) {
        OutlinedTextField(
            state = state,
            label = if (showLabel) { { Text(label) } } else null,
            prefix = if (showLabel) null else { { SpokenLabel(label) } },
            placeholder = placeholder?.let { { Text(it) } },
            readOnly = readOnly,
            inputTransformation = remember(maxLength) { maxLength?.let(::CutAtLength) },
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = minLines),
            keyboardOptions = keyboardOptions,
            onTextLayout = { getResult -> cursorKeeper.layout = getResult },
            supportingText = supportingText,
            modifier = Modifier
                .fillMaxWidth()
                .bringIntoViewRequester(cursorKeeper.requester)
                .onSizeChanged { cursorKeeper.fieldHeight = it.height }
                .onFocusChanged { focused = it.isFocused }
        )
        if (focusedActions != null && (keepsActions || (groupFocused && !readOnly))) {
            Box(Modifier.bringIntoViewRequester(cursorKeeper.actionsRequester)) {
                focusedActions { text -> state.insertAtCursor(text, maxLength) }
            }
        }
    }
}

/**
 * Gives a text box whose visible label is outside it a name for TalkBack: a child of the box, the way
 * Material's own label is. Goes in the box's `prefix`. Text or a description on the box itself would
 * take the place of what is typed in it, and a child without a size is left out of what TalkBack
 * sees, so this one has a size but takes no room.
 */
@Composable
fun SpokenLabel(label: String) = Spacer(
    Modifier
        .layout { measurable, _ ->
            val placeable = measurable.measure(Constraints.fixed(1.dp.roundToPx(), 1.dp.roundToPx()))
            layout(0, 0) { placeable.place(0, 0) }
        }
        .semantics { text = AnnotatedString(label) }
)

/** A field's visible label, above its box. TalkBack skips it: the box itself says it (see [SpokenLabel]). */
@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.semantics { hideFromAccessibility() })
}

/** Takes away the end of what an edit put in, as far as it makes the text longer than [max]; never half a surrogate pair. */
private class CutAtLength(private val max: Int) : InputTransformation {
    override fun SemanticsPropertyReceiver.applySemantics() {
        maxTextLength = max
    }

    override fun TextFieldBuffer.transformInput() {
        val inserted = List(changes.changeCount) { changes.getRange(it) }
        // From the end, so the ranges still to come keep their place.
        for (range in inserted.asReversed()) {
            val excess = length - max
            if (excess <= 0) return
            var from = maxOf(range.min, range.max - excess)
            val splitsPair = from > range.min && charAt(from).isLowSurrogate() && charAt(from - 1).isHighSurrogate()
            if (splitsPair) from--
            delete(from, range.max)
        }
    }
}

/** [text] in place of the selection (or at the cursor), with the cursor after it. Nothing when the whole gets longer than [maxLength]. */
private fun TextFieldState.insertAtCursor(text: String, maxLength: Int?) = edit {
    if (maxLength != null && length - selection.length + text.length > maxLength) return@edit
    val start = selection.min
    replace(start, selection.max, text)
    placeCursorBeforeCharAt(start + text.length)
}

/**
 * The field's own text state, kept in step with [value]: edits go out through [onValueChange], and
 * only a [value] the field never sent (a load) replaces the text.
 */
@Composable
internal fun rememberSyncedState(value: String, onValueChange: (String) -> Unit): TextFieldState {
    // Plain remember, not rememberTextFieldState: a restored copy of old typing must never win over
    // the text the ViewModel reloads from SillyTavern.
    val state = remember { TextFieldState(initialText = value) }
    val echoes = remember { EchoTracker(value) }
    val onChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (echoes.send(text)) onChange(text)
        }
    }
    LaunchedEffect(value) {
        if (echoes.isOutsideChange(value)) state.setTextAndPlaceCursorAtEnd(value)
    }
    return state
}

/** How far the outlined field's box sits below its top edge, leaving room for the label on the border. */
private val OUTLINED_TOP_INSET = 8.dp

/** Extra room kept above and below the cursor, so the line isn't flush with the keyboard. */
private val CURSOR_MARGIN = 24.dp

/** With more of the field than this below the cursor, its actions are left out of view. */
private val ACTIONS_REACH = 280.dp

/** The longest wait for the keyboard to finish opening before bringing the cursor into view anyway. */
private val KEYBOARD_SETTLE_LIMIT = 1.seconds

/**
 * Brings the field's cursor into view after the keyboard opens. The scroll container moves
 * the screen while the keyboard animates in, and the tapped line can end up under it.
 */
private class CursorKeeper(private val state: TextFieldState) {
    val requester = BringIntoViewRequester()

    /** On the actions under the field; does nothing while there are none. */
    val actionsRequester = BringIntoViewRequester()

    /** The field's height in pixels. */
    var fieldHeight = 0

    /** The field's latest text layout, from `onTextLayout`. */
    var layout: (() -> TextLayoutResult?)? = null

    /**
     * Each time the keyboard starts opening (and once at focus, if it is already open), waits up to
     * [KEYBOARD_SETTLE_LIMIT] for it to settle, then brings the cursor's rectangle into view.
     * [textTop] is the text's offset inside the field.
     */
    suspend fun keepInViewAfterKeyboardOpens(
        ime: WindowInsets,
        imeTarget: WindowInsets,
        density: Density,
        textTop: Float
    ) {
        snapshotFlow { imeTarget.getBottom(density) }.collectLatest { target ->
            if (target == 0) return@collectLatest
            withTimeoutOrNull(KEYBOARD_SETTLE_LIMIT) {
                snapshotFlow { ime.getBottom(density) }.first { it == target }
            }
            val cursor = layout?.invoke()?.getCursorRect(state.selection.end) ?: return@collectLatest
            // Room below for the field's actions first, unless they are far away; the cursor has the last word.
            if (fieldHeight - cursor.top < with(density) { ACTIONS_REACH.toPx() }) {
                withFrameNanos {}
                actionsRequester.bringIntoView()
            }
            val margin = with(density) { CURSOR_MARGIN.toPx() }
            requester.bringIntoView(
                Rect(cursor.left, cursor.top + textTop - margin, cursor.right, cursor.bottom + textTop + margin)
            )
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LongTextFieldPreview() {
    TravelingTavernTheme {
        LongTextField(
            value = "A quiet innkeeper who remembers every traveler's name.",
            onValueChange = {},
            label = "Description",
            minLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Tells this field's own edits coming back as `value` (echoes) from a text set from outside (a
 * load). Edits can go out faster than the screen hands them back, so every text sent since the last
 * applied value is kept: a value equal to any of them is an echo, and it and everything sent before
 * it are dropped. Only a value the field never sent replaces the text. Used on the main thread only.
 */
private class EchoTracker(private var applied: String) {
    private val sent = ArrayDeque<String>()

    /** Records [text] as sent; false when it is already the last known text (nothing to send). */
    fun send(text: String): Boolean {
        if (text == (sent.lastOrNull() ?: applied)) return false
        sent.addLast(text)
        return true
    }

    /** True when [value] didn't come from this field and must replace its text. */
    fun isOutsideChange(value: String): Boolean {
        val echo = sent.indexOf(value)
        val outside = echo < 0 && value != applied
        if (echo >= 0) repeat(echo + 1) { sent.removeFirst() }
        if (outside) sent.clear()
        applied = value
        return outside
    }
}
