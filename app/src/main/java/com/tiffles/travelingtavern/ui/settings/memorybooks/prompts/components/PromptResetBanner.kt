package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import com.tiffles.travelingtavern.ui.components.BannerTone
import com.tiffles.travelingtavern.ui.components.InlineBanner
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Memory Books reset one of its prompt files: the phone's copy can be written back (Restore) or let
 * go (Dismiss). [message] takes the copy's date and time.
 */
@Composable
fun PromptResetBanner(
    reset: PromptResetNotice,
    @StringRes message: Int,
    canRestore: Boolean,
    onRestore: () -> Unit,
    onDismiss: () -> Unit
) {
    val taken = remember(reset) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .format(reset.takenAt.atZone(ZoneId.systemDefault()))
    }
    InlineBanner(tone = BannerTone.Neutral, actions = {
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.mb_prompts_reset_dismiss)) }
        TextButton(onClick = onRestore, enabled = canRestore) { Text(stringResource(R.string.mb_prompts_restore)) }
    }) { Text(stringResource(message, taken), style = MaterialTheme.typography.bodyMedium) }
}
