package com.aislebyte.mira.ai

import com.aislebyte.core.Availability
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiAvailabilityMonitorTest {
    @Test fun externallyDownloadingStatusCanBeRecheckedWithoutAnAppDownload() = runTest {
        var actual = Availability.DOWNLOADING
        val monitor = AiAvailabilityMonitor(backgroundScope) { actual }
        monitor.refresh(); runCurrent()
        actual = Availability.AVAILABLE
        monitor.refresh(); runCurrent()
        assertEquals(actual, monitor.state.value)
    }
    @Test fun freshCheckRecoversFromAnUnavailableStatus() = runTest {
        var actual = Availability.UNAVAILABLE
        val monitor = AiAvailabilityMonitor(backgroundScope) { actual }
        monitor.refresh(); runCurrent()
        assertEquals(actual, monitor.state.value)
        actual = Availability.AVAILABLE
        monitor.refresh(); runCurrent()
        assertEquals(actual, monitor.state.value)
        assertFalse(monitor.checking.value)
    }
    @Test fun simultaneousRefreshesShareOneCheck() = runTest {
        var calls = 0
        val gate = CompletableDeferred<Availability>()
        val monitor = AiAvailabilityMonitor(backgroundScope) { calls++; gate.await() }
        monitor.refresh(); monitor.refresh(); runCurrent(); monitor.refresh()
        assertEquals(1, calls); assertTrue(monitor.checking.value)
        gate.complete(Availability.AVAILABLE); runCurrent()
        assertEquals(Availability.AVAILABLE, monitor.state.value)
    }
    @Test fun timeoutOrExceptionReleasesCheckAndAllowsRetry() = runTest {
        var hangs = true
        val monitor = AiAvailabilityMonitor(backgroundScope) { if (hangs) awaitCancellation() else error("synthetic status error") }
        monitor.refresh(); runCurrent(); advanceTimeBy(5001); runCurrent()
        assertEquals(Availability.FAILED, monitor.state.value)
        assertFalse(monitor.checking.value)
        hangs = false; monitor.refresh(); runCurrent()
        assertEquals(Availability.FAILED, monitor.state.value)
        assertFalse(monitor.checking.value)
    }
    @Test fun statusBeforeDownloadCannotOverwriteDownloadAndFinishChecksAgain() = runTest {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val monitor = AiAvailabilityMonitor(backgroundScope) {
            calls++
            if (calls == 1) withContext(NonCancellable) { gate.await() }
            Availability.AVAILABLE
        }
        monitor.refresh(); runCurrent(); monitor.beginDownload(); monitor.refresh()
        gate.complete(Unit); runCurrent()
        assertEquals(Availability.DOWNLOADING, monitor.state.value)
        assertEquals(1, calls)
        monitor.finishDownload(false); runCurrent()
        assertEquals(Availability.AVAILABLE, monitor.state.value)
        assertEquals(2, calls)
    }
}
