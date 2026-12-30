package com.tiffles.travelingtavern.ui.memorybooks.summaries.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.components.DoneBar
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** One summary's whole [text] to edit, in place of the cards. Done and Back both return to them; the edits stay. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SummaryTextEditor(
    heading: String,
    text: String,
    onTextChange: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(heading) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        bottomBar = { DoneBar(onDone = onBack) }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            LongTextField(
                value = text,
                onValueChange = onTextChange,
                label = stringResource(R.string.summary_review_field_summary),
                minLines = MIN_LINES,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                supportingText = if (text.isBlank()) {
                    { Text(stringResource(R.string.summary_review_text_empty), color = MaterialTheme.colorScheme.error) }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Tall enough that the summary fills most of a phone screen. */
private const val MIN_LINES = 12

@Preview(name = "Summary text · light", showBackground = true, widthDp = 390, heightDp = 844)
@Preview(name = "Summary text · dark", showBackground = true, widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SummaryTextEditorPreview() {
    TravelingTavernTheme {
        SummaryTextEditor(
            heading = "Arc 1 of 2",
            text = "Mara found the keeper waiting with the lamp unlit.",
            onTextChange = {},
            onBack = {}
        )
    }
}
