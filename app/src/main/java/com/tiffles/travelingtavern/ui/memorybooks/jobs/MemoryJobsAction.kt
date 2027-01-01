package com.tiffles.travelingtavern.ui.memorybooks.jobs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.ui.memorybooks.jobs.components.MemoryJobsIcon
import com.tiffles.travelingtavern.ui.theme.AppColors

/**
 * The memory jobs icon for a top bar (Chat, the Chats tab), with its sheet. [onOpenChat] opens the
 * chat a memory waits for review on; [onOpenFullSillyTavern] is a failed job's way out.
 */
@Composable
fun MemoryJobsAction(
    onOpenChat: (characterId: String, chatFile: String) -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: MemoryJobsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MemoryJobsIcon(count = state.count, failedOnly = state.failedOnly, onClick = viewModel::openSheet)
    if (state.sheetOpen) {
        AppColors {
            MemoryJobsSheet(
                state = state,
                actions = MemoryJobsSheetActions(
                    onCancel = viewModel::requestCancel,
                    onRetry = viewModel::retry,
                    onDismissFailed = viewModel::dismissFailed,
                    onOpenReview = { id -> viewModel.openReview(id)?.let { onOpenChat(it.characterId, it.chatFile) } },
                    onOpenFullSillyTavern = {
                        viewModel.dismissSheet()
                        onOpenFullSillyTavern()
                    }
                ),
                onConfirmCancel = viewModel::confirmCancel,
                onKeepJob = viewModel::cancelConfirm,
                onDismiss = viewModel::dismissSheet
            )
        }
    }
}
