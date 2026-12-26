package com.tiffles.travelingtavern.ui.chat.continuechat.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.NewChatFailure
import com.tiffles.travelingtavern.domain.model.chats.NewChatResult
import com.tiffles.travelingtavern.ui.chat.continuechat.ContinueChatUiState
import com.tiffles.travelingtavern.ui.chat.continuechat.MemoriesCard
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Why the last start made no chat, the one filled button, and what happens to the old chat. */
@Composable
internal fun StartChatBar(uiState: ContinueChatUiState, onStart: () -> Unit) {
    FormBottomBar {
        uiState.failure?.let { ErrorLine(failureText(it), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        Button(onClick = onStart, enabled = uiState.canStart, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (uiState.isStarting) R.string.continue_chat_starting else R.string.chat_start_new))
        }
        Text(
            stringResource(if (uiState.text.isBlank()) R.string.continue_chat_blank else R.string.continue_chat_stays),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun failureText(failed: NewChatResult.Failed): String {
    val reason = when (failed.failure) {
        NewChatFailure.Busy -> R.string.continue_chat_busy
        NewChatFailure.Editing -> R.string.continue_chat_editing
        NewChatFailure.NotOpen -> R.string.continue_chat_not_open
        NewChatFailure.NotLoaded -> R.string.continue_chat_not_loaded
        NewChatFailure.CopyFailed -> R.string.continue_chat_copy_failed
        NewChatFailure.SaveFailed, NewChatFailure.NotSent -> R.string.continue_chat_save_failed
        NewChatFailure.NoAnswer -> R.string.continue_chat_no_answer
    }
    return listOfNotNull(stringResource(reason), failed.copyName?.let { stringResource(R.string.continue_chat_copy_left, it) }).joinToString(" ")
}

@Preview(name = "Start bar · light", showBackground = true)
@Preview(name = "Start bar · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StartChatBarPreview() {
    TravelingTavernTheme {
        Surface {
            StartChatBar(
                uiState = ContinueChatUiState(
                    name = "Mara", text = "Hello.", card = MemoriesCard.Off(null),
                    failure = NewChatResult.Failed(NewChatFailure.SaveFailed, "Harbor Story Part 2")
                ),
                onStart = {}
            )
        }
    }
}
