package com.tiffles.travelingtavern.ui.settings.memorybooks.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.AutoMemoryCount
import com.tiffles.travelingtavern.domain.model.memorybooks.HideAfterMemory
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksLimits
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettings
import java.text.NumberFormat

/** The values each number setting offers (within Memory Books' limits); the current value is added when it isn't one of them. */
internal object MemoryBooksChoices {
    val AUTO_MESSAGES = listOf(5, 10, 15, 20, 25, 30, 40, 50, 75, 100, 150, 200)
    val AUTO_TOKENS = listOf(1_000, 2_000, 4_000, 6_000, 8_000, 12_000, 16_000, 24_000, 32_000)
    val KEEP_VISIBLE = listOf(0, 1, 2, 3, 4, 5, 6, 8, 10, 15, 20, 30, 40, 50)
    val EARLIER_MEMORIES = MemoryBooksLimits.EARLIER_MEMORIES.toList()
    val MAX_LENGTH = listOf(0, 1_000, 2_000, 3_000, 4_000, 6_000, 8_000, 12_000, 16_000)

    fun withCurrent(values: List<Int>, current: Int?): List<Int> = (values + listOfNotNull(current)).distinct().sorted()
}

private fun formatted(value: Int): String = NumberFormat.getIntegerInstance().format(value)

/** "Every 50 messages" / "Every 4,000 tokens"; null when either part can't be read. */
@Composable
internal fun howOftenLabel(settings: MemoryBooksSettings): String? = when (settings.autoCount) {
    AutoMemoryCount.Messages -> settings.autoMessages?.let { pluralStringResource(R.plurals.mb_settings_every_messages, it, formatted(it)) }
    AutoMemoryCount.Tokens -> settings.autoTokens?.let { pluralStringResource(R.plurals.mb_settings_every_tokens, it, formatted(it)) }
    null -> null
}

@Composable
internal fun hideLabel(hide: HideAfterMemory): String = stringResource(
    when (hide) {
        HideAfterMemory.Nothing -> R.string.mb_settings_hide_nothing
        HideAfterMemory.UpToLastMemory -> R.string.mb_settings_hide_all
        HideAfterMemory.LastMemoryOnly -> R.string.mb_settings_hide_last
    }
)

@Composable
internal fun keepVisibleLabel(messages: Int): String =
    if (messages == 0) stringResource(R.string.mb_settings_keep_visible_none)
    else pluralStringResource(R.plurals.mb_settings_messages, messages, formatted(messages))

@Composable
internal fun earlierMemoriesLabel(count: Int): String =
    if (count == 0) stringResource(R.string.mb_settings_earlier_none)
    else pluralStringResource(R.plurals.mb_settings_memories, count, formatted(count))

@Composable
internal fun maxLengthLabel(tokens: Int): String =
    if (tokens == 0) stringResource(R.string.mb_settings_max_length_sillytavern)
    else pluralStringResource(R.plurals.mb_settings_tokens, tokens, formatted(tokens))

@Composable
internal fun countLabel(count: Int, kind: AutoMemoryCount): String = when (kind) {
    AutoMemoryCount.Messages -> pluralStringResource(R.plurals.mb_settings_messages, count, formatted(count))
    AutoMemoryCount.Tokens -> pluralStringResource(R.plurals.mb_settings_tokens, count, formatted(count))
}

/** How often's Messages / Tokens switch, above its list of values. */
@Composable
internal fun CountSwitch(count: AutoMemoryCount, onCount: (AutoMemoryCount) -> Unit) {
    val kinds = listOf(AutoMemoryCount.Messages to R.string.mb_settings_count_messages, AutoMemoryCount.Tokens to R.string.mb_settings_count_tokens)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        kinds.forEachIndexed { index, (kind, label) ->
            SegmentedButton(
                selected = kind == count,
                onClick = { onCount(kind) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = kinds.size)
            ) { Text(stringResource(label)) }
        }
    }
}

/** A hint line under a sheet's heading. */
@Composable
internal fun SheetHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp)
    )
}
