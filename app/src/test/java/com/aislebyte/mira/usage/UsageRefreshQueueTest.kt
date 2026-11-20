package com.aislebyte.mira.usage

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class UsageRefreshQueueTest {
    @Test fun immediateSelfRefreshDoesNotCreateADuplicateWorker() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var calls = 0
            lateinit var queue: UsageRefreshQueue
            queue = UsageRefreshQueue(scope) { calls++; if(calls == 1) queue.request() }
            queue.request(); assertEquals(2, calls)
        } finally { scope.cancel() }
    }
    @Test(timeout = 3000) fun anEligibilityChangeDuringAnEarlierCheckIsNotLost() = runBlocking {
        var ready = false; val seen = mutableListOf<Boolean>(); val gate = CompletableDeferred<Unit>()
        val queue = UsageRefreshQueue(this) { seen += ready; if(seen.size == 1) gate.await() }
        queue.request(); yield(); assertEquals(listOf(false), seen)
        ready = true; queue.request(); gate.complete(Unit); yield(); yield()
        assertEquals(listOf(false, true), seen)
    }
    @Test(timeout = 3000) fun overlappingRefreshesCoalesceIntoOneFollowUp() = runBlocking {
        var calls = 0; val gate = CompletableDeferred<Unit>()
        val queue = UsageRefreshQueue(this) { calls++; if(calls == 1) gate.await() }
        queue.request(); yield(); assertEquals(1, calls)
        repeat(5) { queue.request() }; gate.complete(Unit); yield(); yield()
        assertEquals(2, calls)
    }
    @Test(timeout = 3000) fun cancellationDropsQueuedWorkWithoutCorruptingANewRequest() = runBlocking {
        var calls = 0; val gate = CompletableDeferred<Unit>()
        val queue = UsageRefreshQueue(this) { calls++; if(calls == 1) withContext(NonCancellable) { gate.await() } }
        queue.request(); yield(); assertEquals(1, calls); queue.request(); queue.cancel(); queue.request(); yield()
        gate.complete(Unit); yield(); yield(); assertEquals(2, calls)
    }
}
