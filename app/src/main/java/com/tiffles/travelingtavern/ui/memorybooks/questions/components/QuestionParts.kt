package com.tiffles.travelingtavern.ui.memorybooks.questions.components

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.memorybooks.questions.MemoryQuestionError
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * What a question's sheet holds: [title], [text], what went wrong with the last answer, the answers in [content],
 * the quiet [laterLabel] button and an optional last line, [note]. A bar shows while an answer [isWorking].
 */
@Composable
internal fun QuestionSheetContent(
    title: String,
    text: AnnotatedString,
    laterLabel: String,
    isWorking: Boolean,
    error: MemoryQuestionError?,
    onLater: () -> Unit,
    note: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        error?.let {
            Text(
                stringResource(it.textRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        content()
        if (isWorking) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        TextButton(onClick = onLater, enabled = !isWorking, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(laterLabel) }
        note?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

internal fun MemoryQuestionError.textRes(): Int = when (this) {
    MemoryQuestionError.Busy -> R.string.memory_question_busy
    MemoryQuestionError.ChatLoading -> R.string.chat_loading_try_again
    MemoryQuestionError.Failed -> R.string.memory_question_failed
}

/** The question's main answer: filled, full width. */
@Composable
internal fun QuestionButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) { Text(label) }
}

/** An answer that opens another step: an icon, a [label], a [line] about it and a chevron, on a card. */
@Composable
internal fun QuestionCard(@DrawableRes icon: Int, label: String, line: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** [text] with each of [parts], which are in it, drawn stronger. */
@Composable
internal fun emphasized(text: String, vararg parts: String): AnnotatedString {
    val style = SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
    return buildAnnotatedString {
        append(text)
        parts.forEach { part ->
            val start = text.indexOf(part)
            if (start >= 0) addStyle(style, start, start + part.length)
        }
    }
}

/** "messages 1–50", or "message 7" for a single one; with a capital at a sentence's [isStart]. */
@Composable
internal fun messagesText(messages: IntRange, isStart: Boolean = false): String =
    if (messages.first == messages.last) {
        stringResource(if (isStart) R.string.memory_question_message_start else R.string.memory_question_message, messages.first)
    } else {
        stringResource(if (isStart) R.string.memory_question_messages_start else R.string.memory_question_messages, messages.first, messages.last)
    }

@Preview(name = "Question parts · light", showBackground = true)
@Preview(name = "Question parts · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun QuestionPartsPreview() {
    TravelingTavernTheme {
        Surface {
            QuestionSheetContent(
                title = "Where should Wren's memories go?",
                text = emphasized("It's time for a memory of messages 1–50.", "messages 1–50"),
                laterLabel = "Not now",
                isWorking = true,
                error = MemoryQuestionError.Busy,
                onLater = {},
                note = "Nothing is sent yet."
            ) {
                QuestionButton("Try again", enabled = true, onClick = {})
                QuestionCard(R.drawable.ic_book_add, "Make a new lorebook", "Named \"Wren memories\". You can change it.", enabled = true, onClick = {})
            }
        }
    }
}
