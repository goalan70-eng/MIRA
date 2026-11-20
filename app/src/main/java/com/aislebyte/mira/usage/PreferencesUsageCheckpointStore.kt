package com.aislebyte.mira.usage

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Two local time watermarks only; never app names, packages, durations or event history. */
class PreferencesUsageCheckpointStore(context: Context, name: String = "mira-usage-v1") : UsageCheckpointStore {
    private val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val mutex = Mutex()
    override suspend fun load(): UsageCheckpoint = mutex.withLock { withContext(Dispatchers.IO) {
        UsageCheckpoint(preferences.getLong("armedAt", 0), preferences.getLong("lastSignalAt", 0)).also {
            require(it.armedAt >= 0 && it.lastSignalAt >= 0)
        }
    } }
    override suspend fun save(checkpoint: UsageCheckpoint): Unit = mutex.withLock { withContext(Dispatchers.IO) {
        require(checkpoint.armedAt >= 0 && checkpoint.lastSignalAt >= 0)
        check(preferences.edit().putLong("armedAt", checkpoint.armedAt).putLong("lastSignalAt", checkpoint.lastSignalAt).commit())
    } }
    override suspend fun clear(): Unit = mutex.withLock { withContext(Dispatchers.IO) {
        if (preferences.all.isNotEmpty()) check(preferences.edit().clear().commit())
    } }
}
