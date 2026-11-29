package com.aislebyte.mira.usage

enum class AiApp(val packageName: String, val label: String) {
    CHATGPT("com.openai.chatgpt", "ChatGPT"),
    CLAUDE("com.anthropic.claude", "Claude"),
    GEMINI("com.google.android.apps.bard", "Gemini")
}

internal enum class UsageEventKind {
    RESUMED, PAUSED, STOPPED, SCREEN_OFF, SCREEN_ON, KEYGUARD_SHOWN, KEYGUARD_HIDDEN,
    SHUTDOWN, STARTUP, OTHER
}

/** Receives only allowlisted targets; raw package and activity names never enter this reducer. */
internal class UsageEventsReducer(
    private val fromMillis: Long,
    private val toMillis: Long,
    private val warmupFromMillis: Long = fromMillis,
) {
    private data class Activity(val target: AiApp, val instanceId: Int)

    private var valid = warmupFromMillis in 0..fromMillis && fromMillis - warmupFromMillis <= MAX_WINDOW_MILLIS && fromMillis >= 0 && toMillis > fromMillis &&
        toMillis - fromMillis <= MAX_WINDOW_MILLIS
    private var lastAt = warmupFromMillis
    private var eventCount = 0
    private val active = mutableSetOf<Activity>()
    private var since = fromMillis
    private var total = 0L
    private var shutdown = false
    private var screenOn = true
    private var keyguardHidden = true

    fun accept(atMillis: Long, kind: UsageEventKind, target: AiApp? = null, instanceId: Int = 0) {
        if (!valid) return
        if (++eventCount > MAX_EVENTS || atMillis < warmupFromMillis || atMillis > toMillis || atMillis < lastAt) {
            valid = false
            active.clear()
            return
        }
        lastAt = atMillis
        if (kind == UsageEventKind.SHUTDOWN) {
            // The persisted shutdown timestamp is not the actual foreground ending time.
            active.clear()
            shutdown = true
            return
        }
        if (kind == UsageEventKind.STARTUP) {
            active.clear()
            shutdown = false
            screenOn = true
            keyguardHidden = true
            return
        }
        if (shutdown) return

        when (kind) {
            UsageEventKind.RESUMED -> {
                if (!screenOn || !keyguardHidden) return
                if (target == null) {
                    close(atMillis)
                } else {
                    val activity = Activity(target, instanceId)
                    if (activity !in active) {
                        accountThrough(atMillis)
                        active.add(activity)
                    }
                }
            }
            UsageEventKind.PAUSED, UsageEventKind.STOPPED -> {
                if (target != null) {
                    val activity = Activity(target, instanceId)
                    if (activity in active) {
                        accountThrough(atMillis)
                        active.remove(activity)
                    }
                }
            }
            UsageEventKind.SCREEN_OFF -> { close(atMillis); screenOn = false }
            UsageEventKind.KEYGUARD_SHOWN -> { close(atMillis); keyguardHidden = false }
            UsageEventKind.SCREEN_ON -> screenOn = true
            UsageEventKind.KEYGUARD_HIDDEN -> keyguardHidden = true
            else -> Unit
        }
    }

    private fun close(atMillis: Long) {
        accountThrough(atMillis)
        active.clear()
    }

    private fun accountThrough(atMillis: Long) {
        if (active.isNotEmpty()) total += (atMillis - maxOf(since, fromMillis)).coerceAtLeast(0L)
        since = atMillis
    }

    /** Never extrapolate an unclosed interval to the end of the query window. */
    fun totalMillis(): Long? = if (valid) total else null

    companion object {
        const val MAX_WINDOW_MILLIS = 15 * 60 * 1000L
        const val MAX_EVENTS = 5_000
    }
}
