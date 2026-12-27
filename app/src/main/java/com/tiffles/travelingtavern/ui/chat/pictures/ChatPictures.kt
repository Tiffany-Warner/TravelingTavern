package com.tiffles.travelingtavern.ui.chat.pictures

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tiffles.travelingtavern.ui.chat.pictures.change.ChangePictureHost
import com.tiffles.travelingtavern.ui.chat.pictures.change.ChangePictureViewModel
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureViewModel

/** The taps on pictures in Chat: each opens the large view, and Change it on a card opens its sheet here. */
@Composable
internal fun ChatPictures(large: LargePictureViewModel, change: ChangePictureViewModel, onOpenPicture: () -> Unit) {
    val openPicture by rememberUpdatedState(onOpenPicture)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(large) {
        large.taps.collect { picture ->
            // Not over a screen that was opened meanwhile.
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@collect
            large.open(picture)
            openPicture()
        }
    }
    ChangePictureHost(change)
}
