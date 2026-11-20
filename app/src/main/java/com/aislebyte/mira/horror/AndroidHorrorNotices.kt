package com.aislebyte.mira.horror

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import com.aislebyte.core.Language
import com.aislebyte.mira.MainActivity
import com.aislebyte.mira.MiraApplication
import com.aislebyte.mira.R
import com.aislebyte.mira.usage.AndroidAiUsageReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Standard app notifications only. In-memory tickets deliberately fail closed on process restart. */
class AndroidHorrorNotices(private val context: Context, private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private val policy = HorrorNoticePolicy()
    private val usageReader by lazy { AndroidAiUsageReader(context) }
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val failure = MutableStateFlow(false)
    val failed = failure.asStateFlow()
    internal val pending get() = policy.pending

    fun canPost(): Boolean = (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
        manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun sync(gate: NoticeGate) { if (policy.sync(gate)) cancelNative() }
    fun enter() { policy.enter(); cancelNative() }
    fun leave(situation: NoticeSituation): Boolean {
        val notice = policy.leave(situation, clock()) ?: return false
        return try {
            alarms.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, notice.dueAt, alarmIntent(notice.id))
            failure.value = false; true
        } catch (_: Exception) { policy.cancel(); failure.value = true; false }
    }
    fun deliver(id: String): Boolean {
        if (!canPost()) { policy.cancel(); cancelNative(); return false }
        val pending = policy.pending?.takeIf { it.id == id } ?: return false
        if (pending.situation == NoticeSituation.USAGE_ECHO && !usageReader.hasAccess()) {
            policy.cancel()
            cancelNative()
            return false
        }
        val notice = policy.take(id, clock()) ?: return false
        return try {
            val korean = notice.language == Language.KO
            val channelName = if (korean) "MIRA 이야기 연출" else "MIRA story effects"
            manager.createNotificationChannel(NotificationChannel(CHANNEL, channelName, NotificationManager.IMPORTANCE_HIGH).apply {
                description = if (korean) "Android 알림 설정에서 MIRA의 허구 연출 알림을 관리할 수 있어요."
                else "Manage fictional MIRA story notices in Android notification settings."
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            })
            val open = PendingIntent.getActivity(context, 4302, Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            manager.notify(NOTIFICATION_ID, Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_mira).setContentTitle(HorrorNoticeCopy.title(notice.language))
                .setContentText(HorrorNoticeCopy.body(notice.situation, notice.language))
                .setCategory(Notification.CATEGORY_REMINDER).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setLocalOnly(true).setAutoCancel(true).setOnlyAlertOnce(true).setTimeoutAfter(60_000)
                .setContentIntent(open).build())
            alarms.cancel(alarmIntent(id))
            failure.value = false; true
        } catch (_: Exception) { failure.value = true; false }
    }
    private fun alarmIntent(id: String) = PendingIntent.getBroadcast(context, 4301,
        Intent(context, HorrorNoticeReceiver::class.java).setAction(ACTION).putExtra("event_id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun cancelNative() {
        try { alarms.cancel(alarmIntent("")); manager.cancel(NOTIFICATION_ID) }
        catch (_: Exception) { failure.value = true }
    }
    companion object {
        const val CHANNEL = "mira_fictional_story"
        const val NOTIFICATION_ID = 4300
        const val ACTION = "com.aislebyte.mira.FICTIONAL_STORY_NOTICE"
    }
}

class HorrorNoticeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AndroidHorrorNotices.ACTION) return
        val id = intent.getStringExtra("event_id")?.takeIf { it.matches(Regex("[A-Za-z0-9-]{1,64}")) } ?: return
        (context.applicationContext as? MiraApplication)?.horrorNotices?.deliver(id)
    }
}
