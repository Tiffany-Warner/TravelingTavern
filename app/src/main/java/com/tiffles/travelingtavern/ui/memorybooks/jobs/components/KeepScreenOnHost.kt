package com.tiffles.travelingtavern.ui.memorybooks.jobs.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.ui.memorybooks.jobs.KeepScreenOnViewModel

/**
 * Keeps the screen on while Memory Books makes a memory or a summary, on whichever screen the app
 * shows. Draws nothing. Android ignores it while the app isn't on screen.
 */
@Composable
fun KeepScreenOnHost(viewModel: KeepScreenOnViewModel = hiltViewModel()) {
    val keepOn by viewModel.keepOn.collectAsStateWithLifecycle()
    if (keepOn) Spacer(Modifier.keepScreenOn())
}
