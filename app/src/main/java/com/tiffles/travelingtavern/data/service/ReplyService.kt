package com.tiffles.travelingtavern.data.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.data.session.LeaseLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The reply foreground service: a `shortService` that keeps the app's process out of the
 * cached state, so Android doesn't freeze the WebView's renderer or cut its connections while a
 * reply, or a service's answer, finishes in the background. Started and stopped through
 * [AndroidReplyServiceController]; started again in the foreground, its time limit is renewed.
 * It always calls `startForeground` first, then stops itself once the controller no longer
 * wants it.
 *
 * At the time limit (`onTimeout`, about 3 minutes) [LeaseLifecycle] decides what happens before
 * the service stops; Android allows only a few seconds after it (measured on device).
 */
@AndroidEntryPoint
class ReplyService : Service() {

    @Inject
    lateinit var controller: AndroidReplyServiceController

    @Inject
    lateinit var leaseLifecycle: LeaseLifecycle

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watch: Job? = null
    private var timedOut = false
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification(intent),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
        )
        timedOut = false
        lastStartId = startId
        if (watch?.isActive != true) {
            watch = scope.launch {
                controller.wanted.first { !it }
                stopNow()
            }
        }
        return START_NOT_STICKY
    }

    /** API 34: the `shortService` time limit. */
    override fun onTimeout(startId: Int) = onTimeLimit()

    /** API 35+: the time limit, with the service type. Both may be called; handled once. */
    override fun onTimeout(startId: Int, fgsType: Int) = onTimeLimit()

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun onTimeLimit() {
        if (timedOut) return
        timedOut = true
        Log.i(TAG, "Time limit reached")
        // From here LeaseLifecycle decides when the service stops, not the reply's end.
        watch?.cancel()
        leaseLifecycle.onReplyServiceTimeout(::stopNow)
    }

    private fun stopNow() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // Not when another start is on its way: Android ends an app whose foreground start is never answered.
        stopSelf(lastStartId)
    }

    private fun notification(intent: Intent?): Notification {
        val manager = NotificationManagerCompat.from(this)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.reply_channel_name))
                .build()
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentText(getString(textOf(intent)))
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    @StringRes
    private fun textOf(intent: Intent?): Int = when (intent?.getStringExtra(EXTRA_WORK)) {
        ReplyServiceWork.ServiceRequest.name -> R.string.service_request_notification_text
        else -> R.string.reply_notification_text
    }

    companion object {
        private const val TAG = "ReplyService"
        private const val CHANNEL_ID = "replies_in_progress"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_WORK = "work"

        /** Starts this service for [work]. */
        fun intent(context: Context, work: ReplyServiceWork): Intent =
            Intent(context, ReplyService::class.java).putExtra(EXTRA_WORK, work.name)
    }
}
