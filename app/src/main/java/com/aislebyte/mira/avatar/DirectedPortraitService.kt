package com.aislebyte.mira.avatar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.aislebyte.core.Language
import com.aislebyte.mira.MainActivity
import com.aislebyte.mira.MiraApplication
import com.aislebyte.mira.R
import com.aislebyte.mira.preferredMiraLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Keeps the process running, with a visible notice and a cancel action, while a requested horror
 * portrait finishes after the user leaves. It starts no work of its own and never restarts a request.
 */
class DirectedPortraitService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null
    private val portraits get() = (application as MiraApplication).directedPortraits

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Required after startForegroundService, even if the request has already ended.
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        } else startForeground(NOTIFICATION_ID, notice())
        watching?.cancel()
        watching = scope.launch {
            portraits.active.first { !it }
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /** Android's short-service limit. Two bounded model calls finish well inside it. */
    override fun onTimeout(startId: Int) {
        portraits.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notice(): Notification {
        val language = (application as MiraApplication).applicationLanguage()
            ?: preferredMiraLanguage(resources.configuration.locales)
        val korean = language == Language.KO
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(
            CHANNEL, if (korean) "MIRA 이미지 만들기" else "MIRA image creation", NotificationManager.IMPORTANCE_LOW,
        ))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getBroadcast(this, 0, Intent(this, DirectedPortraitCancelReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mira)
            .setContentTitle("MIRA")
            .setContentText(if (korean) "공포 연출 이미지를 만들고 있어요." else "Creating your horror portrait.")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, if (korean) "취소" else "Cancel", stop).build())
            .setOngoing(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    internal companion object {
        const val CHANNEL = "mira_portrait_progress"
        const val NOTIFICATION_ID = 4310
    }
}

class DirectedPortraitCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as MiraApplication).directedPortraits.cancel()
    }
}
