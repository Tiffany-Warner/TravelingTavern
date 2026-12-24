package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload

/**
 * Save for a prompt editor, with one line under it: what saving does, or, once [saved], that it went
 * through and where the page reload stands.
 */
@Composable
fun PromptSaveBar(canSave: Boolean, saved: Boolean, reload: PromptReload, onSave: () -> Unit) {
    val line = when {
        !saved -> stringResource(R.string.mb_prompt_save_note)
        else -> promptReloadLine(reload) ?: stringResource(R.string.mb_prompt_saved)
    }
    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp)) {
        Button(onClick = onSave, enabled = canSave, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.mb_prompt_save)) }
        Text(
            line,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )
    }
}
