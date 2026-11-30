package com.aislebyte.mira.avatar

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Runs one explicitly requested horror portrait outside any screen, so leaving the page, the room or
 * the app does not stop it. Main-thread confined.
 */
internal class DirectedPortraitRunner(private val scope: CoroutineScope, private val keepAlive: () -> Unit) {
    private val running = MutableStateFlow(false)
    val active = running.asStateFlow()
    private var job: Job? = null

    /** The controller doing the work. A recreated screen adopts it to show progress and cancel. */
    var controller: AvatarController? = null
        private set

    fun start(target: AvatarController, reference: AvatarImage, batch: Boolean = false) {
        if (running.value) return
        running.value = true
        controller = target
        keepAlive()
        val request = scope.launch {
            val work = launch {
                if (batch) target.prepareHorrorCandidates(reference) else target.prepareDirectedPortrait(reference)
            }
            // Withdrawn consent, a reset or a new face also ends the model call in flight.
            val withdrawal = launch {
                target.state.first { it.directing }
                target.state.first { !it.directing }
                work.cancel()
            }
            work.join()
            withdrawal.cancel()
        }
        job = request
        request.invokeOnCompletion {
            job = null
            controller = null
            running.value = false
        }
    }

    fun cancel() { job?.cancel() }
}
