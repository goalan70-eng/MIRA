package com.aislebyte.mira.voice

import com.aislebyte.core.SceneDelivery
import com.aislebyte.core.Language
import com.aislebyte.core.Revision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

enum class VoicePhase { IDLE, LISTENING, RECOGNIZING, SPEECH_PENDING, SPEAKING }
enum class VoiceNotice { NONE, OFF, PERMISSION_REQUIRED, UNAVAILABLE, STALE, FAILED, TOO_LONG, TIMED_OUT, STOPPED }
data class VoiceEnvironment(val foreground: Boolean = false, val loaded: Boolean = false, val blocked: Boolean = false,
                            val revision: Revision = Revision(), val language: Language = Language.KO)
data class VoiceState(val enabled: Boolean = false, val autoRead: Boolean = false, val checking: Boolean = false,
                      val sttService: Boolean = false, val sttReady: Boolean = false, val ttsReady: Boolean = false, val ttsTimedOut: Boolean = false,
                      val microphoneGranted: Boolean = false, val phase: VoicePhase = VoicePhase.IDLE, val transcript: String? = null,
                      val performancePause: Boolean = false, val speakingMessageId: String? = null, val mouthOpen: Float = 0f, val notice: VoiceNotice = VoiceNotice.OFF)

/** Main-thread coordinator. Voice drafts are ephemeral; this class cannot send or save a chat. */
class VoiceController(private val input: LocalSpeechInput, private val output: LocalSpeechOutput, private val scope: CoroutineScope,
                      private val permission: () -> Boolean, private val current: (VoiceEnvironment) -> Boolean = { true },
                      private val readable: (String, String) -> Boolean = { _, _ -> true },
                      private val now: () -> Long = { System.nanoTime() / 1_000_000 },
                      private val inputTimeoutMs: Long = 30_000, private val outputTimeoutMs: Long = 60_000) {
    private val mutable = MutableStateFlow(VoiceState())
    val state = mutable.asStateFlow()
    private var environment = VoiceEnvironment()
    private var closed = false
    private var token = 0L
    private var probe = 0L
    private var readinessChecked = false
    private var preparation: Job? = null
    private var guard: Job? = null
    private var interlude: Job? = null
    private var queuedSpeech: Job? = null
    private fun eligible(e: VoiceEnvironment = environment) = !closed && state.value.enabled && e.foreground && e.loaded && !e.blocked && current(e)
    private fun halt(notice: VoiceNotice, transcript: String? = null) {
        token++; guard?.cancel(); guard = null
        queuedSpeech?.cancel(); queuedSpeech = null
        interlude?.cancel(); interlude = null
        input.cancel(); output.stop()
        mutable.value = state.value.copy(phase = VoicePhase.IDLE, performancePause = false, speakingMessageId = null, mouthOpen = 0f, transcript = transcript, notice = notice)
    }
    private fun cancelProbe() { probe++; preparation?.cancel(); preparation = null; mutable.value = state.value.copy(checking = false) }
    fun sync(environment: VoiceEnvironment) {
        if (closed || this.environment == environment) return
        val previous = this.environment
        this.environment = environment
        cancelProbe(); halt(if (state.value.enabled) VoiceNotice.NONE else VoiceNotice.OFF)
        if (previous.language != environment.language) {
            readinessChecked = false
            mutable.value = state.value.copy(sttReady = false, ttsReady = false, ttsTimedOut = false)
        }
        if (eligible() && (!previous.foreground || !previous.loaded || previous.language != environment.language || (!state.value.sttReady && !state.value.ttsReady))) refresh()
    }
    fun setEnabled(enabled: Boolean) {
        if (closed) return
        cancelProbe(); halt(if (enabled) VoiceNotice.NONE else VoiceNotice.OFF)
        readinessChecked = false
        mutable.value = state.value.copy(enabled = enabled, autoRead = if (enabled) state.value.autoRead else false, sttReady = false, ttsReady = false, ttsTimedOut = false)
        if (enabled) refresh()
    }
    fun setAutoRead(enabled: Boolean) { if (!closed) mutable.value = state.value.copy(autoRead = enabled && state.value.enabled) }
    fun ensureReadiness() {
        if (!readinessChecked && !state.value.checking) refresh()
    }

    fun refresh() {
        if (!eligible() || state.value.phase != VoicePhase.IDLE) return
        cancelProbe()
        readinessChecked = false
        val serial = probe; val snapshot = environment
        val granted = permission(); val service = input.serviceAvailable()
        mutable.value = state.value.copy(checking = true, microphoneGranted = granted, sttService = service, sttReady = false, ttsReady = false, ttsTimedOut = false)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            suspend fun capability(action: suspend () -> Boolean): Boolean = try { withTimeoutOrNull(6000) { action() } ?: false }
                catch (c: CancellationException) { throw c } catch (_: RuntimeException) { false }
            val ready = coroutineScope {
                val stt = async { capability { service && granted && input.supports(snapshot.language) } }
                val tts = async { output.checkReadiness(snapshot.language) }
                stt.await() to tts.await()
            }
            if (serial == probe && environment == snapshot && eligible(snapshot)) {
                readinessChecked = true
                mutable.value = state.value.copy(checking = false, sttReady = ready.first && permission(), ttsReady = ready.second == VoiceReadiness.READY,
                    ttsTimedOut = ready.second == VoiceReadiness.TIMED_OUT)
            }
        }
        preparation = job; job.start()
    }
    private fun watch(serial: Long, snapshot: VoiceEnvironment, listening: Boolean, id: String = "", text: String = "") {
        val began = now(); val limit = if (listening) inputTimeoutMs else outputTimeoutMs
        val job = scope.launch(start = CoroutineStart.LAZY) {
            while (serial == token) {
                if (!eligible(snapshot) || environment != snapshot || (!listening && !readable(id, text))) { halt(VoiceNotice.STALE); break }
                if (listening && !permission()) { mutable.value = state.value.copy(microphoneGranted = false); halt(VoiceNotice.PERMISSION_REQUIRED); break }
                val remaining = limit - (now() - began)
                if (remaining <= 0) { halt(VoiceNotice.TIMED_OUT); break }
                if (!listening && state.value.phase == VoicePhase.SPEAKING) mutable.value = state.value.copy(mouthOpen = LipSync.opening(true, now() - speakingAt, rangeAt?.let { now() - it }))
                delay(minOf(80L, remaining))
            }
        }
        guard = job; job.start()
    }
    private var speakingAt = 0L
    private var rangeAt: Long? = null
    fun listen() {
        if (!eligible()) return
        if (!permission()) { halt(VoiceNotice.PERMISSION_REQUIRED); mutable.value = state.value.copy(microphoneGranted = false); return }
        if (!state.value.sttReady || !input.serviceAvailable()) { halt(VoiceNotice.UNAVAILABLE); return }
        halt(VoiceNotice.NONE); val serial = token; val snapshot = environment
        mutable.value = state.value.copy(phase = VoicePhase.LISTENING, microphoneGranted = true)
        val accepted = input.start(snapshot.language) { event ->
            if (serial != token) return@start
            if (!eligible(snapshot) || environment != snapshot || !permission()) { halt(VoiceNotice.STALE); return@start }
            when (event) {
                VoiceInputEvent.Ready -> Unit
                VoiceInputEvent.EndOfSpeech -> mutable.value = state.value.copy(phase = VoicePhase.RECOGNIZING)
                VoiceInputEvent.Failed -> halt(VoiceNotice.FAILED)
                is VoiceInputEvent.Result -> when {
                    event.text.length > 1000 -> halt(VoiceNotice.TOO_LONG)
                    event.text.isBlank() -> halt(VoiceNotice.FAILED)
                    else -> halt(VoiceNotice.NONE, event.text)
                }
            }
        }
        if (serial == token) { if (accepted) watch(serial, snapshot, true) else halt(VoiceNotice.UNAVAILABLE) }
    }
    fun speak(messageId: String, text: String, delivery: SceneDelivery? = null) {
        if (!eligible()) return
        if (text.length > 3000) { halt(VoiceNotice.TOO_LONG); return }
        if (text.isBlank() || !readable(messageId, text)) { halt(VoiceNotice.UNAVAILABLE); return }
        if (state.value.checking || !state.value.ttsReady) {
            if (state.value.phase != VoicePhase.IDLE) return
            if (!state.value.checking) refresh()
            val snapshot = environment
            val serial = token
            queuedSpeech?.cancel()
            val job = scope.launch(start = CoroutineStart.LAZY) {
                val ready = state.first { !it.checking }.ttsReady
                if (serial != token || environment != snapshot || !eligible(snapshot) || !readable(messageId, text)) return@launch
                queuedSpeech = null
                if (ready) speak(messageId, text, delivery) else halt(VoiceNotice.UNAVAILABLE)
            }
            queuedSpeech = job
            job.start()
            return
        }
        halt(VoiceNotice.NONE)
        val serial = token
        val snapshot = environment
        val split = delivery?.let { sentenceBreak.find(text)?.range?.last?.plus(1) }
        val pauseMs = when (delivery) {
            SceneDelivery.HESITANT -> 850L
            SceneDelivery.DEADPAN -> 650L
            SceneDelivery.BRIGHT -> 450L
            null -> 0L
        }
        fun valid() = eligible(snapshot) && environment == snapshot && readable(messageId, text)
        fun play(part: String, first: Boolean) {
            if (serial != token) return
            if (!valid()) { halt(VoiceNotice.STALE); return }
            rangeAt = null
            var ended = false
            val accepted = output.speak(part, java.util.UUID.randomUUID().toString()) callback@{ event ->
                if (serial != token || ended) return@callback
                if (!valid()) { halt(VoiceNotice.STALE); return@callback }
                when (event) {
                    VoiceOutputEvent.Started -> {
                        speakingAt = now()
                        mutable.value = state.value.copy(phase = VoicePhase.SPEAKING, performancePause = false, mouthOpen = LipSync.opening(true, 0))
                    }
                    is VoiceOutputEvent.Range -> if (event.start >= 0 && event.end in (event.start + 1)..part.length) rangeAt = now()
                    is VoiceOutputEvent.AudioGenerated -> Unit
                    VoiceOutputEvent.Failed -> {
                        mutable.value = state.value.copy(ttsReady = false)
                        halt(VoiceNotice.FAILED)
                    }
                    VoiceOutputEvent.Finished -> {
                        ended = true
                        if (first && split != null) {
                            mutable.value = state.value.copy(phase = VoicePhase.SPEECH_PENDING, performancePause = true, mouthOpen = 0f)
                            interlude = scope.launch {
                                delay(pauseMs)
                                if (serial == token) {
                                    mutable.value = state.value.copy(performancePause = false)
                                    play(text.substring(split).trimStart(), false)
                                }
                            }
                        } else halt(VoiceNotice.NONE)
                    }
                }
            }
            if (!accepted && serial == token) {
                mutable.value = state.value.copy(ttsReady = false)
                halt(VoiceNotice.UNAVAILABLE)
            }
        }
        mutable.value = state.value.copy(phase = VoicePhase.SPEECH_PENDING, speakingMessageId = messageId)
        play(if (split == null) text else text.substring(0, split), true)
        if (serial == token) watch(serial, snapshot, false, messageId, text)
    }
    private val sentenceBreak = Regex("""[.!?。！？…]+(?=\s+\S)""")
    fun takeTranscript(draft: String = ""): String? {
        if (!eligible()) { halt(VoiceNotice.STALE); return null }
        val text = VoiceDraftPolicy.append(draft, state.value.transcript ?: return null) ?: return null
        mutable.value = state.value.copy(transcript = null); return text
    }
    fun stop() { if (!closed) { cancelProbe(); halt(VoiceNotice.STOPPED) } }
    fun close() {
        if (closed) return
        closed = true; cancelProbe(); halt(VoiceNotice.OFF); input.close(); output.close()
        mutable.value = VoiceState()
    }
}

object LipSync {
    fun opening(speaking: Boolean, elapsedMs: Long, sinceRangeMs: Long? = null, frozen: Boolean = false, reducedMotion: Boolean = false): Float {
        if (!speaking || frozen || reducedMotion || elapsedMs < 0) return 0f
        return (.18 + .62 * kotlin.math.abs(kotlin.math.sin((sinceRangeMs ?: elapsedMs).coerceAtLeast(0) / 130.0))).toFloat()
    }
}
