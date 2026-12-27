package com.tiffles.travelingtavern.ui.chat.realtime

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import java.time.ZonedDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

/** The phone's date and time, new with every minute. It stops in the background and is right again on return. */
@Composable
fun rememberMinuteClock(): State<ZonedDateTime> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(ZonedDateTime.now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = ZonedDateTime.now()
                delay(value.untilNextMinute())
            }
        }
    }
}

/** How long the clock keeps showing the same minute. */
internal fun ZonedDateTime.untilNextMinute(): Duration = 1.minutes - second.seconds - nano.nanoseconds
