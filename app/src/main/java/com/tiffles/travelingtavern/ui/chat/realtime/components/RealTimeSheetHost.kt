package com.tiffles.travelingtavern.ui.chat.realtime.components

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.tiffles.travelingtavern.ui.chat.realtime.RealTimeUiState
import com.tiffles.travelingtavern.ui.chat.realtime.RealTimeViewModel

/**
 * The Real time sheet while it is open. It closes when the screen under it goes away for another one (not on
 * a rotation); behind its own list of cities it stays open, and shows again once that screen is back.
 */
@Composable
fun RealTimeSheetHost(
    state: RealTimeUiState,
    viewModel: RealTimeViewModel,
    onOpenCities: () -> Unit,
    onEditPrompts: () -> Unit
) {
    val activity = LocalActivity.current
    DisposableEffect(viewModel) {
        onDispose { if (activity?.isChangingConfigurations != true) viewModel.onScreenLeft() }
    }
    // Not while a back gesture only shows a bit of the screen.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onScreenResumed() }
    if (!state.isOpen || state.isChoosingHome) return
    RealTimeSheet(
        state = state,
        onSetOn = viewModel::setOn,
        onSetNoticesAway = viewModel::setNoticesAway,
        onChooseHome = {
            viewModel.onChooseHome()
            onOpenCities()
        },
        onEditPrompts = onEditPrompts,
        onDismiss = viewModel::dismiss
    )
}
