package com.aislebyte.mira.briefing

import androidx.core.content.edit
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.aislebyte.mira.MiraApplication
import com.aislebyte.mira.data.KeystoreCipher
import org.json.JSONArray

internal fun androidFocusBriefing(context: Context): FocusBriefing {
    val preferences = context.getSharedPreferences("mira-focus-briefing", Context.MODE_PRIVATE)
    val cipher = KeystoreCipher("mira_focus_preferences")
    val selectionKey = "selected-packages-v1"
    val initialPackages = try {
        preferences.getString(selectionKey, null)?.let { encrypted ->
            val decoded = JSONArray(cipher.decrypt(encrypted, selectionKey))
            (0 until decoded.length()).mapTo(mutableSetOf()) { decoded.getString(it) }
        }.orEmpty()
    } catch (_: Exception) { emptySet() }
    val manager = context.getSystemService(NotificationManager::class.java)
    val component = ComponentName(context, FocusNotificationListener::class.java)
    val access = {
        try { manager.isNotificationListenerAccessGranted(component) }
        catch (_: SecurityException) { false }
    }
    val handler = Handler(Looper.getMainLooper())
    val timerToken = Any()
    return FocusBriefing(
        initial = FocusBriefingState(
            enabled = preferences.getBoolean("enabled", false), accessGranted = access(),
            selectedPackages = initialPackages,
        ),
        access = access,
        persist = { enabled, packages ->
            preferences.edit {
                putBoolean("enabled", enabled)
                if (packages.isEmpty()) remove(selectionKey)
                else try {
                    putString(selectionKey, cipher.encrypt(JSONArray(packages.toList()).toString(), selectionKey))
                } catch (_: Exception) {
                    // Keep this session usable, but never restore a stale allowlist after a Keystore failure.
                    remove(selectionKey)
                    putBoolean("enabled", false)
                }
            }
        },
        elapsed = SystemClock::elapsedRealtime,
        scheduleExpiry = { delay, action ->
            handler.removeCallbacksAndMessages(timerToken)
            if (delay != null) handler.postDelayed(Runnable { action() }, timerToken, delay)
        },
        infer = { (context as MiraApplication).localEngine.classifyFocusNotifications(it) },
    )
}

class FocusNotificationListener : NotificationListenerService() {
    private val briefing by lazy { FocusBriefing.get(this) }

    override fun onListenerConnected() {
        super.onListenerConnected()
        briefing.refreshAccess()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.user != Process.myUserHandle()) return
        briefing.onPosted(sbn.key, sbn.packageName, sbn.postTime) {
            try {
                val notification = sbn.notification
                if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return@onPosted "" to ""
                val extras = notification.extras
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)
                val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT).bounded(FocusBriefing.MAX_TEXT)
                     .ifBlank {
                        buildString {
                            for (line in extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty()) {
                                if (length >= FocusBriefing.MAX_TEXT) break
                                if (!line.isNullOrBlank()) {
                                    if (isNotEmpty()) append(' ')
                                    append(line.bounded(FocusBriefing.MAX_TEXT - length))
                                }
                            }
                        }
                    }
                    .ifBlank { extras.getCharSequence(Notification.EXTRA_TEXT).bounded(FocusBriefing.MAX_TEXT) }
                title.bounded(FocusBriefing.MAX_TITLE) to text
            } catch (_: RuntimeException) {
                // Other apps control their extras and can supply unparcelable values.
                "" to ""
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null && sbn.user == Process.myUserHandle()) briefing.onRemoved(sbn.key)
    }

    override fun onListenerDisconnected() {
        briefing.disconnected()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        briefing.disconnected()
        super.onDestroy()
    }

    private fun CharSequence?.bounded(limit: Int) = this?.take(limit)?.toString().orEmpty()
}
