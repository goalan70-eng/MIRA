package com.aislebyte.mira.usage

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import android.os.UserManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException

/** Returns one local aggregate. No event, cross-app identifier, or class name leaves this call. */
class AndroidAiUsageReader(context: Context) : AiUsageReader {
    private val appContext = context.applicationContext

    fun hasAccess(): Boolean = try {
        val user = appContext.getSystemService(UserManager::class.java)
        val appOps = appContext.getSystemService(AppOpsManager::class.java)
        user?.isUserUnlocked == true && appOps?.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), appContext.packageName
        ) == AppOpsManager.MODE_ALLOWED
    } catch (_: RuntimeException) {
        false
    }

    override suspend fun foregroundMillis(fromMillis: Long, toMillis: Long): Long? {
        if (fromMillis < 0 || toMillis <= fromMillis ||
            toMillis - fromMillis > UsageEventsReducer.MAX_WINDOW_MILLIS || !hasAccess()) return null

        val total = withContext(Dispatchers.IO) {
            try {
                currentCoroutineContext().ensureActive()
                if (!hasAccess()) return@withContext null
                val manager = appContext.getSystemService(UsageStatsManager::class.java) ?: return@withContext null
                // Android R+ can return null while the user is not unlocked.
                val warmup = (fromMillis - UsageEventsReducer.MAX_WINDOW_MILLIS).coerceAtLeast(0L)
                val events = manager.queryEvents(warmup, toMillis) ?: return@withContext null
                val reducer = UsageEventsReducer(fromMillis, toMillis, warmup)
                val event = UsageEvents.Event()
                // getInstanceId is NOT part of the public SDK, including API 36.1. Use only
                // short-lived allowlisted activity identities, with no reflection/hidden APIs.
                // Different real instances of the same class cannot be distinguished here.
                val activityIds = mutableMapOf<Pair<AiApp, String>, Int>()
                var count = 0
                while (events.hasNextEvent()) {
                    currentCoroutineContext().ensureActive()
                    if (!events.getNextEvent(event)) throw IOException("Incomplete usage interval")
                    val kind = eventKind(event.eventType)
                    if (kind == UsageEventKind.OTHER) continue
                    if (++count > UsageEventsReducer.MAX_EVENTS) throw IOException("Incomplete usage interval")
                    var target: AiApp? = null
                    var activityId = 0
                    if (kind == UsageEventKind.RESUMED || kind == UsageEventKind.PAUSED || kind == UsageEventKind.STOPPED) {
                        val packageName = event.packageName ?: return@withContext null
                        target = AiApp.entries.firstOrNull { it.packageName == packageName }
                        if (target != null) {
                            // Missing activity identity makes pause/resume pairing ambiguous.
                            val className = event.className?.takeIf { it.isNotBlank() } ?: return@withContext null
                            activityId = activityIds.getOrPut(target to className) { activityIds.size + 1 }
                        }
                    }
                    reducer.accept(event.timeStamp, kind, target, activityId)
                }
                if (!hasAccess()) null else reducer.totalMillis() ?: throw IOException("Invalid usage interval")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                null
            }
        }
        // Permission may have changed while dispatching back to the caller.
        return if (hasAccess()) total else null
    }

    private fun eventKind(type: Int): UsageEventKind = when (type) {
        UsageEvents.Event.ACTIVITY_RESUMED -> UsageEventKind.RESUMED
        UsageEvents.Event.ACTIVITY_PAUSED -> UsageEventKind.PAUSED
        UsageEvents.Event.ACTIVITY_STOPPED -> UsageEventKind.STOPPED
        UsageEvents.Event.SCREEN_NON_INTERACTIVE -> UsageEventKind.SCREEN_OFF
        UsageEvents.Event.SCREEN_INTERACTIVE -> UsageEventKind.SCREEN_ON
        UsageEvents.Event.KEYGUARD_SHOWN -> UsageEventKind.KEYGUARD_SHOWN
        UsageEvents.Event.KEYGUARD_HIDDEN -> UsageEventKind.KEYGUARD_HIDDEN
        UsageEvents.Event.DEVICE_SHUTDOWN -> UsageEventKind.SHUTDOWN
        UsageEvents.Event.DEVICE_STARTUP -> UsageEventKind.STARTUP
        else -> UsageEventKind.OTHER
    }
}
