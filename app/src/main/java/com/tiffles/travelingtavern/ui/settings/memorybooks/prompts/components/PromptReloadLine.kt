package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReloadWait

/** What the page reload after a prompt save is doing, in one line; null when nothing is waiting. */
@Composable
fun promptReloadLine(reload: PromptReload): String? = when (reload) {
    PromptReload.Idle -> null
    PromptReload.Pending, PromptReload.Reloading -> stringResource(R.string.mb_prompt_reload_reloading)
    PromptReload.NextLoad -> stringResource(R.string.mb_prompt_reload_next_load)
    is PromptReload.Waiting -> stringResource(
        when (reload.reason) {
            PromptReloadWait.Reply -> R.string.mb_prompt_reload_reply
            PromptReloadWait.Memory, PromptReloadWait.Review -> R.string.mb_prompt_reload_memory
            PromptReloadWait.Edit -> R.string.mb_prompt_reload_edit
            PromptReloadWait.Picture -> R.string.mb_prompt_reload_picture
        }
    )
}
