package com.aislebyte.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Shared by all rooms. Only an accepted cloud scene starts the playback interval. */
class CloudSceneSpacing(
    private val clock: () -> Long,
    initialMinutes: Int = DEFAULT_MINUTES,
    elapsedAtRestoreMs: Long? = null,
    private val saveMinutes: (Int) -> Unit = {},
    private val saveStart: (Long) -> Unit = {},
) {
    companion object {
        const val DEFAULT_MINUTES = 5
        val choices = listOf(1, DEFAULT_MINUTES, 15, 30)
    }

    private val selected = MutableStateFlow(initialMinutes.takeIf { it in choices } ?: DEFAULT_MINUTES)
    val minutes = selected.asStateFlow()
    private var lastStart = elapsedAtRestoreMs?.let { clock() - it.coerceIn(0L, choices.last() * 60_000L) }

    @Synchronized fun setMinutes(value: Int) {
        require(value in choices)
        saveMinutes(value)
        selected.value = value
    }

    private fun ready(time: Long) = lastStart?.let { time - it >= selected.value * 60_000L } ?: true
    @Synchronized fun canStart() = ready(clock())

    @Synchronized fun tryStart(): Boolean {
        val time = clock()
        if (!ready(time)) return false
        saveStart(time)
        lastStart = time
        return true
    }
}
