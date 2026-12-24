package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.SpokenLabel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * One of the form's text fields: [label] and [tokens] over [hint] over the box. [info] adds the
 * circled i that opens its explanation. [tokens] null shows nothing. With [offersNames] the two
 * name buttons appear under the box while it has the focus.
 */
@Composable
fun CharacterTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    readOnly: Boolean,
    minLines: Int,
    onInfo: (CharacterInfo) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    tokens: Int? = null,
    info: CharacterInfo? = null,
    placeholder: String? = null,
    offersNames: Boolean = true
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldHeader(label = label, hint = hint, tokens = tokens.takeIf { value.isNotEmpty() }, info = info, onInfo = onInfo)
        LongTextField(
            value = value,
            onValueChange = onValueChange,
            label = label,
            showLabel = false,
            placeholder = placeholder,
            readOnly = readOnly,
            minLines = minLines,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            focusedActions = if (offersNames) { insert -> NameChips(onInsert = insert, onInfo = onInfo) } else null,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** [label] (with its [info] icon) and the token count on one line, [hint] under it. */
@Composable
fun FieldHeader(
    label: String,
    onInfo: (CharacterInfo) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    tokens: Int? = null,
    info: CharacterInfo? = null
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FieldLabel(label, modifier = Modifier.weight(1f, fill = false))
                info?.let { CharacterInfoIcon(it, onInfo) }
            }
            tokens?.let { TokenCountText(it) }
        }
        hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** How many tokens a text has, beside its label. */
@Composable
fun TokenCountText(tokens: Int) {
    Text(
        pluralStringResource(R.plurals.entry_tokens, tokens, tokens),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** A field's visible label. TalkBack skips it: the box itself says it (see [SpokenLabel]). */
@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.semantics { hideFromAccessibility() })
}

/** Puts the stand-ins for the two names in at the cursor. */
@Composable
fun NameChips(onInsert: (String) -> Unit, onInfo: (CharacterInfo) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 4.dp)
    ) {
        NameChip(stringResource(R.string.character_their_name)) { onInsert(THEIR_NAME) }
        NameChip(stringResource(R.string.character_your_name)) { onInsert(YOUR_NAME) }
        Row(modifier = Modifier.padding(start = 12.dp)) { CharacterInfoIcon(CharacterInfo.Names, onInfo) }
    }
}

@Composable
private fun NameChip(label: String, onClick: () -> Unit) =
    AssistChip(onClick = onClick, label = { Text(label) }, shape = CircleShape)

/** SillyTavern's macros for the character's and the user's name. */
private const val THEIR_NAME = "{{char}}"
private const val YOUR_NAME = "{{user}}"

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterTextFieldPreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CharacterTextField(
                    label = "Reminder during the chat",
                    value = "{{char}} changes the subject when her old job comes up.",
                    onValueChange = {},
                    readOnly = false,
                    minLines = 2,
                    onInfo = {},
                    hint = "Repeated near the newest messages.",
                    tokens = 13,
                    info = CharacterInfo.Reminder
                )
                NameChips(onInsert = {}, onInfo = {})
            }
        }
    }
}
