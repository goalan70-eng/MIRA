package com.aislebyte.mira.ui

import androidx.compose.runtime.*
import kotlinx.coroutines.delay

/** How long a scene's changed portrait stays before the usual one returns. */
internal const val PORTRAIT_HOLD_MS = 5_000L

/** One hold per scene. [ended] runs once the changed portrait has gone, for whatever reason. */
@Stable
internal class PortraitHold(private val ended: () -> Unit) {
    var scene by mutableStateOf<String?>(null)
        private set
    private var last: String? = null
    val active get() = scene != null
    fun show(id: String?) {
        if (id == null || id == last) return
        // A scene that follows closely still gets the next picture.
        if (scene != null) ended()
        last = id; scene = id
    }
    fun release() {
        if (scene != null) { scene = null; ended() }
    }
}

/** The hold ends after [PORTRAIT_HOLD_MS], on recovery, or as soon as the effects are not [allowed]. */
@Composable
internal fun rememberPortraitHold(room: String, allowed: Boolean, ended: () -> Unit): PortraitHold {
    val latest by rememberUpdatedState(ended)
    val hold = remember(room) { PortraitHold { latest() } }
    LaunchedEffect(hold, hold.scene) {
        if (hold.scene != null) { delay(PORTRAIT_HOLD_MS); hold.release() }
    }
    LaunchedEffect(hold, allowed, hold.scene) { if (!allowed) hold.release() }
    return hold
}
