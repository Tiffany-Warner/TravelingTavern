package com.tiffles.travelingtavern.ui.settings.presets.rules

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.presets.PresetRules
import com.tiffles.travelingtavern.domain.model.presets.RuleChange
import com.tiffles.travelingtavern.domain.model.presets.RuleEffect
import com.tiffles.travelingtavern.domain.model.presets.RulePlace
import com.tiffles.travelingtavern.domain.model.presets.TextRule
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.settings.presets.TextRulesUiState
import com.tiffles.travelingtavern.ui.settings.presets.rules.components.TextRuleCard
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * What a preset's text rules do, one card each, with one switch for all of them. In place of the list of presets: for
 * a file that is being imported as well as for a preset that is there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextRulesPage(
    uiState: TextRulesUiState,
    onSwitch: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    BackHandler(onBack = onBack)
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.text_rules_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                TextRulesUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                TextRulesUiState.LoadFailed -> EmptyState(
                    message = stringResource(R.string.text_rules_failed),
                    actionLabel = stringResource(R.string.text_rules_try_again),
                    onAction = onRetry
                )
                is TextRulesUiState.Content -> RuleList(uiState, onSwitch)
            }
        }
    }
}

@Composable
private fun RuleList(content: TextRulesUiState.Content, onSwitch: (Boolean) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(contentType = "switch") { RulesSwitch(content, onSwitch) }
        items(content.rules.rules) { TextRuleCard(it) }
        val off = content.rules.offInFile
        if (off > 0) {
            item(contentType = "off") {
                Text(
                    pluralStringResource(R.plurals.text_rules_off_in_file, off, off),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun RulesSwitch(content: TextRulesUiState.Content, onSwitch: (Boolean) -> Unit) {
    Column(modifier = Modifier.padding(bottom = 8.dp)) {
        SwitchRow(
            label = stringResource(R.string.text_rules_use),
            checked = content.on,
            onCheckedChange = onSwitch,
            enabled = !content.generating && !content.isChanging,
            supporting = stringResource(R.string.text_rules_use_line)
        )
        if (content.generating) {
            Text(
                stringResource(R.string.presets_generating),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

private val previewRules = PresetRules(
    listOf(
        TextRule(
            "Hide status", RuleChange.Removes, listOf(RulePlace.Replies), RuleEffect.Shown,
            finds = "/<status>[\\s\\S]*?<\\/status>/g", replacesWith = ""
        ),
        TextRule("Mood card", RuleChange.OwnLayout, listOf(RulePlace.Replies), RuleEffect.Shown, hosts = listOf("example.com")),
        TextRule("Straight quotes", RuleChange.Changes, listOf(RulePlace.YourMessages, RulePlace.Replies), RuleEffect.Saved)
    ),
    offInFile = 1
)

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TextRulesPreview() = PagePreview(TextRulesUiState.Content(previewRules, on = false))

@Preview(name = "Failed", showBackground = true)
@Composable
private fun FailedPreview() = PagePreview(TextRulesUiState.LoadFailed)

@Composable
private fun PagePreview(uiState: TextRulesUiState) {
    TravelingTavernTheme { TextRulesPage(uiState, onSwitch = {}, onRetry = {}, onBack = {}) }
}
