package com.tiffles.travelingtavern.ui.settings.presets.rules.components

import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.presets.RuleChange
import com.tiffles.travelingtavern.domain.model.presets.RuleEffect
import com.tiffles.travelingtavern.domain.model.presets.RulePlace
import com.tiffles.travelingtavern.domain.model.presets.TextRule
import com.tiffles.travelingtavern.ui.components.CopyButton
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** One text rule: the author's name for it, what it does in plain words, and the exact rule behind a tap. */
@Composable
fun TextRuleCard(rule: TextRule, modifier: Modifier = Modifier) {
    var showsExact by rememberSaveable { mutableStateOf(false) }
    val resources = LocalResources.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
            Text(rule.name?.take(MAX_NAME_LENGTH) ?: stringResource(R.string.text_rule_no_name), style = MaterialTheme.typography.titleMedium)
            rule.whatLine(resources)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = quiet) }
            EffectLine(rule.effect)
            rule.linkLine(resources)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = quiet) }
            if (showsExact) ExactRule(rule, modifier = Modifier.padding(top = 8.dp))
            LinkButton(if (showsExact) R.string.text_rule_hide else R.string.text_rule_show, onClick = { showsExact = !showsExact })
        }
    }
}

/** A rule that rewrites saved messages stands out: turning it off later doesn't undo that. */
@Composable
private fun EffectLine(effect: RuleEffect) {
    val isForGood = effect == RuleEffect.Saved
    Text(
        stringResource(
            when (effect) {
                RuleEffect.Shown -> R.string.text_rule_shown
                RuleEffect.Sent -> R.string.text_rule_sent
                RuleEffect.ShownAndSent -> R.string.text_rule_shown_and_sent
                RuleEffect.Saved -> R.string.text_rule_saved
            }
        ),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (isForGood) FontWeight.Medium else null,
        color = if (isForGood) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** The rule's own texts, which come from a stranger: plain text only, never HTML. */
@Composable
private fun ExactRule(rule: TextRule, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        rule.finds?.let { ExactText(R.string.text_rule_finds, it, copyLabel = R.string.text_rule_copy_finds.takeIf { _ -> it.isNotEmpty() }) }
        rule.replacesWith?.let {
            if (it.isEmpty()) ExactText(R.string.text_rule_replaces_with, stringResource(R.string.text_rule_nothing))
            else ExactText(R.string.text_rule_replaces_with, it, copyLabel = R.string.text_rule_copy_replaces_with)
        }
        if (rule.leavesOut.isNotEmpty()) ExactText(R.string.text_rule_leaves_out, rule.leavesOut.joinToString("\n"))
        rule.newestMessage?.let { DepthLine(R.string.text_rule_newest, it) }
        rule.oldestMessage?.let { DepthLine(R.string.text_rule_oldest, it) }
    }
}

@Composable
private fun DepthLine(text: Int, depth: Int) {
    Text(
        stringResource(text, depth),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

/** [copyLabel]: what TalkBack calls the Copy button, which copies all of [text]; null for none. */
@Composable
private fun ExactText(label: Int, text: String, copyLabel: Int? = null) {
    var showsAll by rememberSaveable { mutableStateOf(false) }
    val start = remember(text) { text.partFrom(0) }
    val isLong = start.length < text.length
    Column(modifier = Modifier.padding(bottom = 8.dp)) {
        if (copyLabel == null) LabelText(label) else LabelWithCopy(label, copyLabel, text)
        SelectionContainer {
            if (isLong && showsAll) LongText(text) else RuleText(if (isLong) start.withoutLastBreak() else start)
        }
        if (isLong && !showsAll) LinkButton(R.string.text_rule_show_all, onClick = { showsAll = true })
    }
}

@Composable
private fun LabelText(label: Int, modifier: Modifier = Modifier) {
    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
private fun LabelWithCopy(label: Int, copyLabel: Int, text: String) {
    var isTooLong by remember(text) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        LabelText(label, modifier = Modifier.weight(1f))
        CopyButton(stringResource(copyLabel), text = { text }, onResult = { isTooLong = !it })
    }
    if (isTooLong) {
        Text(stringResource(R.string.text_rule_copy_too_long), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
}

/** In parts, in a box of its own that scrolls: a rule can be millions of characters long, too much for one text. */
@Composable
private fun LongText(text: String) {
    val parts = remember(text) { text.inParts() }
    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
        items(parts) { RuleText(it) }
    }
}

@Composable
private fun RuleText(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)

@Composable
private fun LinkButton(label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(0.dp), modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(label)) }
}

private fun TextRule.whatLine(resources: Resources): String? {
    val (anywhere, inPlaces) = when (change ?: return null) {
        RuleChange.Removes -> R.string.text_rule_removes to R.string.text_rule_removes_in
        RuleChange.OwnLayout -> R.string.text_rule_layout to R.string.text_rule_layout_in
        RuleChange.Changes -> R.string.text_rule_changes to R.string.text_rule_changes_in
        RuleChange.Replaces -> R.string.text_rule_replaces to R.string.text_rule_replaces_in
    }
    if (places.isEmpty()) return resources.getString(anywhere)
    return resources.getString(inPlaces, resources.joinWithAnd(places.map { resources.getString(it.text()) }))
}

private fun RulePlace.text(): Int = when (this) {
    RulePlace.YourMessages -> R.string.text_rule_place_yours
    RulePlace.Replies -> R.string.text_rule_place_replies
    RulePlace.SlashCommands -> R.string.text_rule_place_commands
    RulePlace.LorebookEntries -> R.string.text_rule_place_lorebooks
    RulePlace.Thinking -> R.string.text_rule_place_thinking
}

private fun TextRule.linkLine(resources: Resources): String? {
    if (hosts.isEmpty()) return null
    val named = hosts.take(MAX_HOSTS) + listOfNotNull(resources.getString(R.string.text_rule_more_hosts).takeIf { hosts.size > MAX_HOSTS })
    return resources.getString(R.string.text_rule_link, resources.joinWithAnd(named))
}

private fun Resources.joinWithAnd(parts: List<String>): String =
    if (parts.size == 1) parts.single() else getString(R.string.text_rule_list_and, parts.dropLast(1).joinToString(", "), parts.last())

private fun String.inParts(): List<String> {
    val parts = generateSequence(partFrom(0) to 0) { (part, from) -> (from + part.length).takeIf { it < length }?.let { partFrom(it) to it } }
        .map { (part, _) -> part }.toList()
    return parts.dropLast(1).map { it.withoutLastBreak() } + parts.last()
}

/** For a part with another one after it: it is a text of its own, and copying over both puts a line break between them. */
private fun String.withoutLastBreak(): String = removeSuffix("\n")

/** About [SHORT_LENGTH] characters from [start]: up to a line's end if one is near, and never half an emoji. */
private fun String.partFrom(start: Int): String {
    val part = substring(start, minOf(start + SHORT_LENGTH, length))
    val line = part.lastIndexOf('\n') + 1
    return when {
        start + part.length == length -> part
        line > SHORT_LENGTH / 2 -> part.take(line)
        part.last().isHighSurrogate() -> part.dropLast(1)
        else -> part
    }
}

private const val SHORT_LENGTH = 2000
private const val MAX_NAME_LENGTH = 200
private const val MAX_HOSTS = 3

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TextRuleCardPreview() {
    val rule = TextRule(
        "Straight quotes", RuleChange.Changes, listOf(RulePlace.YourMessages, RulePlace.Replies, RulePlace.Thinking), RuleEffect.Saved,
        hosts = listOf("a.example.com", "b.example.com", "c.example.com", "d.example.com")
    )
    TravelingTavernTheme { TextRuleCard(rule, modifier = Modifier.padding(16.dp)) }
}

@Preview(name = "Exact rule", showBackground = true)
@Composable
private fun ExactRulePreview() {
    TravelingTavernTheme {
        Surface {
            ExactRule(
                TextRule(
                    null, RuleChange.Removes, emptyList(), RuleEffect.Shown, finds = "/<status>[\\s\\S]*?<\\/status>/g", replacesWith = "",
                    leavesOut = listOf("[", "]"), newestMessage = 3
                ),
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}
