package com.aislebyte.mira.usage

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Called from the UI thread. Coalesce refreshes without interrupting a current usage event. */
class UsageRefreshQueue(private val scope: CoroutineScope, private val action: suspend () -> Unit) {
    private var job: Job? = null
    private var requested = false
    fun request() {
        requested = true
        if (job?.isActive == true) return
        // Assign before starting: action may complete without suspending on the UI thread.
        val next = scope.launch(start = CoroutineStart.LAZY) {
            do { requested = false; action() }
            while (currentCoroutineContext().isActive && requested)
        }
        job = next
        next.start()
    }
    fun cancel() { requested = false; job?.cancel(); job = null }
}
