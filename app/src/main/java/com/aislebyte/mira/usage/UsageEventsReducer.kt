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
internal class UsageEventsReducer(private val fromMillis: Long, private val toMillis: Long) {
    private data class Active(val target: AiApp, val instanceId: Int, val since: Long)

    private var valid = fromMillis >= 0 && toMillis > fromMillis &&
        toMillis - fromMillis <= MAX_WINDOW_MILLIS
    private var lastAt = fromMillis
    private var eventCount = 0
    private var active: Active? = null
    private var total = 0L
    private var shutdown = false
    private var screenOn = true
    private var keyguardHidden = true

    fun accept(atMillis: Long, kind: UsageEventKind, target: AiApp? = null, instanceId: Int = 0) {
        if (!valid) return
        if (++eventCount > MAX_EVENTS || atMillis < fromMillis || atMillis > toMillis || atMillis < lastAt) {
            valid = false
            active = null
            return
        }
        lastAt = atMillis
        if (kind == UsageEventKind.SHUTDOWN) {
            // The persisted shutdown timestamp is not the actual foreground ending time.
            active = null
            shutdown = true
            return
        }
        if (kind == UsageEventKind.STARTUP) {
            active = null
            shutdown = false
            screenOn = true
            keyguardHidden = true
            return
        }
        if (shutdown) return

        when (kind) {
            UsageEventKind.RESUMED -> {
                if (!screenOn || !keyguardHidden) return
                val current = active
                if (current?.target == target && current?.instanceId == instanceId) return
                close(atMillis)
                active = target?.let { Active(it, instanceId, atMillis) }
            }
            UsageEventKind.PAUSED, UsageEventKind.STOPPED -> {
                val current = active
                if (current != null && current.target == target && current.instanceId == instanceId) close(atMillis)
            }
            UsageEventKind.SCREEN_OFF -> { close(atMillis); screenOn = false }
            UsageEventKind.KEYGUARD_SHOWN -> { close(atMillis); keyguardHidden = false }
            UsageEventKind.SCREEN_ON -> screenOn = true
            UsageEventKind.KEYGUARD_HIDDEN -> keyguardHidden = true
            else -> Unit
        }
    }

    private fun close(atMillis: Long) {
        active?.let { total += atMillis - it.since }
        active = null
    }

    /** Never extrapolate an unclosed interval to the end of the query window. */
    fun totalMillis(): Long? = if (valid) total else null

    companion object {
        const val MAX_WINDOW_MILLIS = 15 * 60 * 1000L
        const val MAX_EVENTS = 5_000
    }
}
