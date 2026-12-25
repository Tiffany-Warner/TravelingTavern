package com.tiffles.travelingtavern.ui.chat.continuechat.components

import android.content.res.Configuration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.chat.continuechat.ContinueChatQuestion
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Start, though character [name]'s new memory isn't saved yet. Wait is the filled answer, and what Back and a
 * tap outside do; Start anyway is there only when the memory still goes to its own chat.
 */
@Composable
internal fun WithoutNewMemoryDialog(question: ContinueChatQuestion.WithoutNewMemory, name: String, onStart: () -> Unit, onWait: () -> Unit) {
    AlertDialog(
        onDismissRequest = onWait,
        title = { Text(stringResource(R.string.continue_chat_new_memory_title)) },
        text = {
            Text(
                when {
                    question.isAsking -> stringResource(R.string.memories_make_popup_waiting)
                    !question.canStart -> stringResource(R.string.continue_chat_new_memory_wait_line)
                    question.inReview -> stringResource(R.string.continue_chat_new_memory_review, name)
                    else -> stringResource(R.string.continue_chat_new_memory_making, name)
                }
            )
        },
        confirmButton = {
            Button(onClick = onWait, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.continue_chat_new_memory_wait)) }
        },
        dismissButton = {
            if (question.canStart) TextButton(onClick = onStart) { Text(stringResource(R.string.continue_chat_without_start)) }
        }
    )
}

@Preview(name = "Without the new memory · light")
@Preview(name = "Without the new memory · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WithoutNewMemoryDialogPreview() {
    TravelingTavernTheme {
        WithoutNewMemoryDialog(ContinueChatQuestion.WithoutNewMemory(), name = "Mara", onStart = {}, onWait = {})
    }
}
