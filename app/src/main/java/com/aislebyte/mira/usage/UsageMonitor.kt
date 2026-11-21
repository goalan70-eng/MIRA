package com.aislebyte.mira.usage

import com.aislebyte.core.AiUsageSignal
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/** Local aggregate only. Null means permission, lock, query or bounded-reader failure. */
fun interface AiUsageReader { suspend fun foregroundMillis(fromMillis: Long, toMillis: Long): Long? }

data class UsageCheckpoint(val armedAt: Long = 0, val lastSignalAt: Long = 0)
interface UsageCheckpointStore {
    suspend fun load(): UsageCheckpoint
    suspend fun save(checkpoint: UsageCheckpoint)
    suspend fun clear()
}
class UsageMonitor(private val reader: AiUsageReader, private val store: UsageCheckpointStore, private val now: () -> Long,
                   private val authorized: () -> Boolean = { true }) {
    private val mutex = Mutex()
    suspend fun poll(enabled: Boolean, access: Boolean, eligible: Boolean): AiUsageSignal? = mutex.withLock {
        if (!enabled || !access) { store.clear(); return@withLock null }
        val checkpoint = store.load()
        val time = now()
        if (!eligible || !authorized()) {
            if (checkpoint.armedAt != 0L) store.save(checkpoint.copy(armedAt = 0))
            return@withLock null
        }
        if (time <= 0 || time < checkpoint.armedAt || time < checkpoint.lastSignalAt) return@withLock null
        if (checkpoint.armedAt == 0L) {
            saveWhileAuthorized(checkpoint.copy(armedAt = time))
            return@withLock null
        }
        if (checkpoint.lastSignalAt > 0 && time - checkpoint.lastSignalAt < COOLDOWN_MS) return@withLock null
        val from = maxOf(checkpoint.armedAt, checkpoint.lastSignalAt, time - WINDOW_MS)
        if (time - from < THRESHOLD_MS) return@withLock null
        val duration = reader.foregroundMillis(from, time) ?: run {
            // An unreadable interval can include a permission gap. Start fresh on recovery.
            store.save(checkpoint.copy(armedAt = 0))
            error("Usage access unavailable")
        }
        require(duration in 0..(time - from)) { "Invalid local usage interval" }
        if (!authorized()) { store.save(checkpoint.copy(armedAt = 0)); return@withLock null }
        if (duration < THRESHOLD_MS) return@withLock null
        // Consume evidence before handing it to the session. A failure/cancellation may
        // skip an effect but must not repeat the same observation after restart.
        if (!saveWhileAuthorized(checkpoint.copy(lastSignalAt = time))) return@withLock null
        AiUsageSignal(UUID.randomUUID().toString())
    }
    private suspend fun saveWhileAuthorized(checkpoint: UsageCheckpoint): Boolean {
        store.save(checkpoint)
        if (authorized()) return true
        store.save(checkpoint.copy(armedAt = 0))
        return false
    }

    suspend fun reset() = mutex.withLock { store.clear() }
    companion object { const val WINDOW_MS = 15 * 60_000L; const val THRESHOLD_MS = 2 * 60_000L; const val COOLDOWN_MS = 30 * 60_000L }
}
