package com.aislebyte.mira.usage

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class UsageMonitorTest {
    private class Store(var value: UsageCheckpoint = UsageCheckpoint()) : UsageCheckpointStore {
        var fail = false
        override suspend fun load() = value
        override suspend fun save(checkpoint: UsageCheckpoint) { check(!fail); value = checkpoint }
        override suspend fun clear() { check(!fail); value = UsageCheckpoint() }
    }
    private class Reader : AiUsageReader {
        var calls = 0; var from = 0L; var to = 0L; var duration: Long? = 120_000
        override suspend fun foregroundMillis(fromMillis: Long, toMillis: Long): Long? { calls++; from = fromMillis; to = toMillis; return duration }
    }
    @Test fun consentAndOsDenialNeverReadAndEraseCheckpoint() = runBlocking {
        val reader = Reader(); val store = Store(UsageCheckpoint(10, 20)); val monitor = UsageMonitor(reader, store, { 100_000 })
        assertNull(monitor.poll(false, true, true)); assertEquals(UsageCheckpoint(), store.value)
        store.value = UsageCheckpoint(10, 20); assertNull(monitor.poll(true, false, true))
        assertEquals(UsageCheckpoint(), store.value); assertEquals(0, reader.calls)
    }
    @Test fun firstGrantArmsWithoutRetrospectiveQueryThenThresholdEmits() = runBlocking {
        var time = 10_000L; val reader = Reader(); val store = Store(); val monitor = UsageMonitor(reader, store, { time })
        assertNull(monitor.poll(true, true, true)); assertEquals(time, store.value.armedAt); assertEquals(0, reader.calls)
        time += 120_000; assertNotNull(monitor.poll(true, true, true)); assertEquals(time, store.value.lastSignalAt)
        assertEquals(10_000L, reader.from); assertEquals(time, reader.to)
    }
    @Test fun belowThresholdDoesNotConsumeAndQueryNeverExceedsFifteenMinutes() = runBlocking {
        var time = 10_000L; val reader = Reader().apply { duration = 119_999 }; val store = Store(); val monitor = UsageMonitor(reader, store, { time })
        monitor.poll(true, true, true); time += 2_000_000
        assertNull(monitor.poll(true, true, true)); assertEquals(0L, store.value.lastSignalAt)
        assertEquals(900_000L, reader.to - reader.from)
    }
    @Test fun persistedCooldownBlocksRestartAndFreshSignalsGetUniqueIds() = runBlocking {
        var time = 10_000L; val reader = Reader(); val store = Store(); val first = UsageMonitor(reader, store, { time })
        first.poll(true, true, true); time += 120_000; val signal = first.poll(true, true, true)!!
        val second = UsageMonitor(reader, store, { time }); time += 1000; val calls = reader.calls
        assertNull(second.poll(true, true, true)); assertEquals(calls, reader.calls)
        time += 1_800_000; val fresh = second.poll(true, true, true)!!; assertNotEquals(signal.id, fresh.id)
    }
    @Test fun staleEligibilityRearmsWithoutCollectingIneligibleTime() = runBlocking {
        var time = 10_000L; val reader = Reader(); val store = Store(); val monitor = UsageMonitor(reader, store, { time })
        monitor.poll(true, true, true); time += 300_000; monitor.poll(true, true, false)
        time += 300_000; assertNull(monitor.poll(true, true, true)); assertEquals(time, store.value.armedAt); assertEquals(0, reader.calls)
    }
    @Test fun clockRollbackDoesNotReadOrReplayHistory() = runBlocking {
        val reader = Reader(); val store = Store(UsageCheckpoint(100_000, 150_000)); val monitor = UsageMonitor(reader, store, { 99_000 })
        assertNull(monitor.poll(true, true, true)); assertEquals(0, reader.calls); assertEquals(150_000L, store.value.lastSignalAt)
    }
    @Test fun unavailableReadRearmsBeforeCountingAgain() = runBlocking {
        var time = 150_000L
        val store = Store(UsageCheckpoint(10_000, 0))
        val reader = Reader().apply { duration = null }
        val monitor = UsageMonitor(reader, store, { time })
        assertTrue(runCatching { monitor.poll(true, true, true) }.isFailure)
        reader.duration = 120_000L
        time += 180_000
        assertNull(monitor.poll(true, true, true))
        assertEquals(1, reader.calls)
        time += 120_000
        assertNotNull(monitor.poll(true, true, true))
        assertEquals(time - 120_000, reader.from)
    }

    @Test fun eligibilityLostWhileSavingSignalRequiresFreshStart() = runBlocking {
        var allowed = true
        var time = 150_000L
        val backing = Store(UsageCheckpoint(10_000, 0))
        val store = object : UsageCheckpointStore by backing {
            override suspend fun save(checkpoint: UsageCheckpoint) {
                backing.save(checkpoint)
                if (checkpoint.lastSignalAt == 150_000L) allowed = false
            }
        }
        val reader = Reader()
        val monitor = UsageMonitor(reader, store, { time }, { allowed })
        assertNull(monitor.poll(true, true, true))
        time += UsageMonitor.COOLDOWN_MS + 1
        allowed = true
        assertNull(monitor.poll(true, true, true))
        assertEquals(1, reader.calls)
    }

    @Test fun checkpointFailureCannotReturnASignal() = runBlocking {
        val store = Store(UsageCheckpoint(10_000, 0)).apply { fail = true }; val monitor = UsageMonitor(Reader(), store, { 130_000 })
        assertTrue(runCatching { monitor.poll(true, true, true) }.isFailure)
        assertEquals(0L, store.value.lastSignalAt)
    }
    @Test fun unavailableAndImpossibleDurationsCannotEmit() = runBlocking {
        for (duration in listOf(null, -1L, 900_001L)) {
            val reader = Reader().apply { this.duration = duration }; val store = Store(UsageCheckpoint(10_000, 0))
            val monitor = UsageMonitor(reader, store, { 130_000 })
            assertTrue(runCatching { monitor.poll(true, true, true) }.isFailure); assertEquals(0L, store.value.lastSignalAt)
        }
    }
    @Test(timeout = 5000) fun authorizationWithdrawalDuringReadDiscardsUncooperativeResult() = runBlocking {
        var allowed = true; val started = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>(); val store = Store(UsageCheckpoint(10_000, 0))
        val reader = AiUsageReader { _, _ -> withContext(NonCancellable) { started.complete(Unit); release.await() }; 120_000 }
        val monitor = UsageMonitor(reader, store, { 130_000 }, { allowed })
        val job = async { monitor.poll(true, true, true) }; started.await(); allowed = false; release.complete(Unit)
        assertNull(job.await()); assertEquals(0L, store.value.lastSignalAt)
    }
}
