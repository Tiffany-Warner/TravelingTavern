package com.tiffles.travelingtavern.ui.memorybooks.jobs

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJob
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.ui.components.SheetErrorLine
import com.tiffles.travelingtavern.ui.components.SheetMessage
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.components.outlinedButtonColors
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlinx.coroutines.delay

/** The Memory jobs sheet's taps, grouped so previews and tests stay readable. */
data class MemoryJobsSheetActions(
    val onCancel: (jobId: String) -> Unit = {},
    val onRetry: (jobId: String) -> Unit = {},
    val onDismissFailed: (jobId: String) -> Unit = {},
    val onOpenReview: (previewId: Long) -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {}
)

/** The Memory jobs sheet, and the confirmation before a Cancel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryJobsSheet(
    state: MemoryJobsUiState,
    actions: MemoryJobsSheetActions,
    onConfirmCancel: () -> Unit,
    onKeepJob: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        MemoryJobsSheetContent(state = state, actions = actions)
    }
    if (state.confirmCancel != null) {
        ConfirmDialog(
            title = stringResource(R.string.memory_jobs_cancel_title),
            message = stringResource(R.string.memory_jobs_cancel_message),
            confirmLabel = stringResource(R.string.memory_jobs_cancel_confirm),
            onConfirm = onConfirmCancel,
            onDismiss = onKeepJob
        )
    }
}

/** The sheet's content: title, one line on what it lists, a failed tap's line, one row per job (or a line saying there are none). */
@Composable
fun MemoryJobsSheetContent(state: MemoryJobsUiState, actions: MemoryJobsSheetActions, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
        Text(
            text = stringResource(R.string.memory_jobs_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() }
        )
        Text(
            text = stringResource(R.string.memory_jobs_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
        )
        if (state.actionFailed) {
            SheetErrorLine(stringResource(if (state.isChatLoading) R.string.chat_loading_try_again else R.string.memory_jobs_failed))
        }
        if (state.rows.isEmpty()) SheetMessage(stringResource(R.string.memory_jobs_empty), modifier = Modifier.padding(16.dp))
        state.rows.forEach { row ->
            when (row) {
                is MemoryJobRow.Job -> JobRow(row.job, retrying = row.job.id in state.retrying, actions = actions)
                is MemoryJobRow.Review -> ReviewRow(row, actions)
            }
        }
    }
}

@Composable
private fun JobRow(job: MemoryJob, retrying: Boolean, actions: MemoryJobsSheetActions) {
    val elapsed = rememberElapsed(job.started.takeIf { job.state == MemoryJobState.Making })
    RowLayout(
        state = stateLabel(job.state),
        stateColor = if (job.state == MemoryJobState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        name = chatName(job.chat),
        detail = jobDetail(job, elapsed),
        // Memory Books' own words for it name a review; there is none to open.
        error = if (job.sourcesChanged) stringResource(R.string.memory_jobs_changed) else job.error,
        answers = if (job.state == MemoryJobState.Failed) ({ FailedJobButtons(job, retrying, actions) }) else null
    ) {
        when (job.state) {
            MemoryJobState.Making -> OutlinedButton(onClick = { actions.onCancel(job.id) }, colors = outlinedButtonColors()) { Text(stringResource(R.string.memory_jobs_cancel)) }
            MemoryJobState.Waiting -> Unit
            MemoryJobState.Failed -> FailedJobMenu(onOpenFullSillyTavern = actions.onOpenFullSillyTavern)
        }
    }
}

@Composable
private fun ReviewRow(row: MemoryJobRow.Review, actions: MemoryJobsSheetActions) {
    RowLayout(
        state = stringResource(R.string.memory_jobs_state_review),
        stateColor = MaterialTheme.colorScheme.primary,
        name = chatName(row.chat),
        detail = row.summaryTier ?: stringResource(R.string.memory_jobs_kind_memory),
        error = null
    ) {
        OutlinedButton(onClick = { actions.onOpenReview(row.previewId) }, colors = outlinedButtonColors()) { Text(stringResource(R.string.memory_jobs_open_chat)) }
    }
}

/** Retry, unless it can't help: once the memories changed, only a new summary can. Dismiss takes the job off the list. */
@Composable
private fun FailedJobButtons(job: MemoryJob, retrying: Boolean, actions: MemoryJobsSheetActions) {
    Row(modifier = Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!job.sourcesChanged) {
            OutlinedButton(onClick = { actions.onRetry(job.id) }, enabled = !retrying, colors = outlinedButtonColors()) {
                Text(stringResource(R.string.memory_jobs_retry))
            }
        }
        TextButton(onClick = { actions.onDismissFailed(job.id) }, enabled = !retrying) { Text(stringResource(R.string.memory_jobs_dismiss)) }
    }
}

/** One row: state label, chat name, detail line and error text on the left, with [answers] under them; [buttons] on the right. */
@Composable
private fun RowLayout(
    state: String,
    stateColor: Color,
    name: String,
    detail: String,
    error: String?,
    answers: (@Composable () -> Unit)? = null,
    buttons: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = state, style = MaterialTheme.typography.labelMedium, color = stateColor)
            Text(text = name, style = MaterialTheme.typography.titleMedium)
            Text(text = detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            error?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, maxLines = 4) }
            answers?.invoke()
        }
        buttons()
    }
}

@Composable
private fun FailedJobMenu(onOpenFullSillyTavern: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.memory_jobs_more))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.memory_jobs_open_full)) },
                onClick = {
                    expanded = false
                    onOpenFullSillyTavern()
                }
            )
        }
    }
}

/** The time since [started], counted up each second; null when there is nothing to count. */
@Composable
private fun rememberElapsed(started: TimeMark?): Duration? {
    val elapsed by produceState<Duration?>(started?.elapsedNow(), started) {
        while (started != null) {
            value = started.elapsedNow()
            delay(1.seconds)
        }
    }
    return elapsed
}

@Composable
private fun stateLabel(state: MemoryJobState): String = stringResource(
    when (state) {
        MemoryJobState.Making -> R.string.memory_jobs_state_making
        MemoryJobState.Waiting -> R.string.memory_jobs_state_waiting
        MemoryJobState.Failed -> R.string.memory_jobs_state_failed
    }
)

@Composable
private fun chatName(chat: MemoryChat): String = chat.characterName.ifBlank { stringResource(R.string.memory_jobs_another_chat) }

/** "Messages 14–15 · 0:42" for a memory; a summary or side prompt by its name, with its messages if shown. */
@Composable
private fun jobDetail(job: MemoryJob, elapsed: Duration?): String {
    val first = job.firstMessage
    val last = job.lastMessage
    val parts = listOfNotNull(
        job.title.takeIf { job.kind == MemoryJobKind.Other && it.isNotBlank() },
        if (first != null && last != null) stringResource(R.string.memory_review_scene_range, first, last) else null,
        elapsed?.let { formatElapsed(it) }
    )
    return parts.ifEmpty { listOf(stringResource(R.string.memory_jobs_kind_memory)) }
        .joinToString(stringResource(R.string.memory_review_scene_separator))
}

/** m:ss, as a stopwatch shows it. */
internal fun formatElapsed(elapsed: Duration): String {
    val seconds = elapsed.inWholeSeconds.coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

@Preview(name = "Jobs sheet · light", showBackground = true)
@Preview(name = "Jobs sheet · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryJobsSheetContentPreview() {
    val mara = MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara")
    val iris = MemoryChat(characterId = "Iris.png", chatFile = "Iris - 1", characterName = "Iris")
    fun job(id: String, state: MemoryJobState, kind: MemoryJobKind = MemoryJobKind.Memory, title: String = "Memory", error: String? = null) =
        MemoryJob(id, state, kind, title, firstMessage = 14, lastMessage = 15, started = null, error = error, chat = mara)
    TravelingTavernTheme {
        Surface {
            MemoryJobsSheetContent(
                state = MemoryJobsUiState(
                    rows = listOf(
                        MemoryJobRow.Job(job("1", MemoryJobState.Making)),
                        MemoryJobRow.Review(previewId = 1, chat = iris),
                        MemoryJobRow.Job(job("2", MemoryJobState.Waiting, MemoryJobKind.Other, "Arc")),
                        MemoryJobRow.Job(job("3", MemoryJobState.Failed, error = "The model didn't answer"))
                    )
                ),
                actions = MemoryJobsSheetActions()
            )
        }
    }
}
