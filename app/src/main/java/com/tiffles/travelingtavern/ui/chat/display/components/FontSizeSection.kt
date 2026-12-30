package com.tiffles.travelingtavern.ui.chat.display.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.MessageTextSize
import com.tiffles.travelingtavern.ui.components.SettingsCard
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import com.tiffles.travelingtavern.ui.theme.extendedColors

/** The size of messages' text: one chip per size, and a sample message in it. [selected]: null until the saved one is read. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FontSizeSection(selected: MessageTextSize?, onPick: (MessageTextSize) -> Unit) {
    SettingsCard(stringResource(R.string.chat_display_font_size), supporting = stringResource(R.string.chat_display_font_size_line)) {
        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp).selectableGroup(),
            // Closer than usual, so that all four fit in one line on most phones.
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MessageTextSize.entries.forEach { size ->
                FilterChip(
                    selected = size == selected,
                    onClick = { onPick(size) },
                    label = { Text(stringResource(size.labelRes())) },
                    modifier = Modifier.semantics { role = Role.RadioButton }
                )
            }
        }
        SampleMessage(selected ?: MessageTextSize.Standard)
    }
}

@StringRes
private fun MessageTextSize.labelRes(): Int = when (this) {
    MessageTextSize.Small -> R.string.chat_display_font_small
    MessageTextSize.Standard -> R.string.chat_display_font_standard
    MessageTextSize.Large -> R.string.chat_display_font_large
    MessageTextSize.ExtraLarge -> R.string.chat_display_font_extra_large
}

/**
 * A character's message, with SillyTavern's usual font size as the base. On the page's background color, which sets it apart from the
 * card around it.
 */
@Composable
private fun SampleMessage(size: MessageTextSize) {
    val narration = SpanStyle(fontStyle = FontStyle.Italic, color = MaterialTheme.extendedColors.narration)
    val text = buildAnnotatedString {
        withStyle(narration) { append(stringResource(R.string.chat_display_sample_narration)) }
        append(" ")
        append(stringResource(R.string.chat_display_sample_speech))
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = (TEXT_SIZE * size.scale).sp,
                lineHeight = (LINE_HEIGHT * size.scale).sp
            ),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

/** What messages have in Chat at Standard (clean-theme.css). */
private const val TEXT_SIZE = 16
private const val LINE_HEIGHT = 25

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FontSizeSectionPreview() = TravelingTavernTheme {
    Surface { FontSizeSection(selected = MessageTextSize.Large, onPick = {}) }
}
