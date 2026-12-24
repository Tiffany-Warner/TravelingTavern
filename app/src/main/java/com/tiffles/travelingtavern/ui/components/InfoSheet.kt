package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * A small sheet that explains something in plain words, opened from an [InfoIcon]: a [title],
 * [paragraphs] (see [boldStart] for one that starts with bold words) and an optional quiet last
 * line, [note].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoSheet(title: String, paragraphs: List<AnnotatedString>, onDismiss: () -> Unit, note: String? = null) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        InfoSheetContent(title = title, paragraphs = paragraphs, note = note)
    }
}

/** What [InfoSheet] holds. */
@Composable
fun InfoSheetContent(title: String, paragraphs: List<AnnotatedString>, modifier: Modifier = Modifier, note: String? = null) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
        note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** A paragraph that starts with [bold] words, followed by [rest]. */
fun boldStart(bold: String, rest: String): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold) }
    append(rest)
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun InfoSheetContentPreview() {
    TravelingTavernTheme {
        Surface {
            InfoSheetContent(
                title = "Arcs and Chapters",
                paragraphs = listOf(AnnotatedString("Long chats collect a lot of memories."), boldStart("Arc", ": sums up several memories")),
                note = "Start with an Arc."
            )
        }
    }
}
