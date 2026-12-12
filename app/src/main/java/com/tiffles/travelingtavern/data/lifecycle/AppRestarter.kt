package com.tiffles.travelingtavern.data.lifecycle

import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Starts the app over in a new process, for a state the process can't recover from (the
 * WebView's renderer is gone).
 *
 * - In the foreground the launcher activity opens again in a fresh task. `startActivity` returns
 *   once Android has recorded the new task, so ending the process right after it still lets
 *   Android start that task in a new process.
 * - In the background Android doesn't let the app start an activity, so the process only ends and
 *   the next open is a normal cold start. The foreground state comes from `ProcessLifecycleOwner`,
 *   which turns background about 0.7 s late; a start blocked in that gap also just ends the process.
 * - A second restart within [LOOP_WINDOW] of the last one only ends the process, so a page that
 *   crashes the renderer on every load can't restart the app forever.
 */
@Singleton
class AppRestarter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val foreground: AppForegroundTracker
) {

    // SharedPreferences, not DataStore: the time must be on disk before the process ends, and
    // commit() writes it synchronously.
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    fun restart() {
        val now = SystemClock.elapsedRealtime()
        val last = prefs.getLong(KEY_LAST_RESTART, Long.MIN_VALUE)
        prefs.edit(commit = true) { putLong(KEY_LAST_RESTART, now) }
        when {
            isRepeat(now = now, last = last) -> Log.w(TAG, "Second restart within $LOOP_WINDOW: ending the process only")
            foreground.isForeground.value -> startLauncherTask()
        }
        Process.killProcess(Process.myPid())
    }

    private fun startLauncherTask() {
        val component = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component
        if (component == null) {
            Log.w(TAG, "No launcher activity found: ending the process only")
            return
        }
        context.startActivity(Intent.makeRestartActivityTask(component))
    }

    internal companion object {
        private const val TAG = "AppRestarter"
        private const val PREFS = "app_restarter"
        private const val KEY_LAST_RESTART = "last_restart_elapsed"
        val LOOP_WINDOW: Duration = 30.seconds

        /** [last] is a time from before a reboot when it's later than [now] (elapsed time starts over). */
        internal fun isRepeat(now: Long, last: Long): Boolean =
            last in 0..now && (now - last).milliseconds < LOOP_WINDOW
    }
}
