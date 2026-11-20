package com.aislebyte.mira.ai

import com.aislebyte.core.Availability
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Status checks only: never generates content or initiates a model download. Main-scope owned. */
internal class AiAvailabilityMonitor(private val scope: CoroutineScope, private val lookup: suspend () -> Availability) {
    private val mutable = MutableStateFlow(Availability.NOT_CONFIGURED)
    val state = mutable.asStateFlow()
    private val checkingState = MutableStateFlow(false)
    val checking = checkingState.asStateFlow()
    private var request: Job? = null
    private var revision = 0L
    private var downloading = false

    fun refresh() {
        if (request?.isActive == true || downloading) return
        val ticket = ++revision
        checkingState.value = true
        request = scope.launch {
            try {
                val result = withTimeoutOrNull(5000) { lookup() } ?: Availability.FAILED
                if (ticket == revision) mutable.value = result
            } catch (c: CancellationException) { throw c }
            catch (_: Exception) { if (ticket == revision) mutable.value = Availability.FAILED }
            finally { if (ticket == revision) checkingState.value = false }
        }
    }

    fun beginDownload() {
        invalidate()
        downloading = true
        mutable.value = Availability.DOWNLOADING
    }
    fun finishDownload(failed: Boolean) {
        invalidate()
        downloading = false
        mutable.value = if (failed) Availability.FAILED else Availability.NOT_CONFIGURED
        if (!failed) refresh()
    }
    private fun invalidate() {
        revision++
        request?.cancel()
        request = null
        checkingState.value = false
    }
}
