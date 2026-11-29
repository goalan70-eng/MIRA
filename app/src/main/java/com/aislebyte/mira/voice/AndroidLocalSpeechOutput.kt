package com.aislebyte.mira.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.aislebyte.core.Language
import java.util.Locale
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** Installed offline Android speech only. This is speech synthesis, never model inference. */
class AndroidLocalSpeechOutput(context: Context) : LocalSpeechOutput {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val audioManager = this.context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private var engine: TextToSpeech? = null
    private var initializing: CancellableContinuation<Boolean>? = null
    private var initialized = false
    private var closed = false
    private var selected: OfflineVoiceDescriptor? = null
    private var requestedLocale: Locale? = null
    private var sequence = 0L
    private var focusGeneration = 0L
    private var focus: AudioFocusRequest? = null
    private data class Utterance(val length: Int, val emit: (VoiceOutputEvent) -> Unit)
    private val utterances = mutableMapOf<String, Utterance>()

    override suspend fun prepareEngine(language: Language): Boolean = withContext(Dispatchers.Main.immediate) {
        checkMainThread()
        if (closed) return@withContext false
        val hadExistingEngine = initialized
        if (prepareEngineOnce(language)) return@withContext true
        // If an idle background TTS service died, invalidateEngine() cleared `initialized`; retry once cleanly.
        if (hadExistingEngine && !initialized && !closed) prepareEngineOnce(language) else false
    }

    private suspend fun prepareEngineOnce(language: Language): Boolean {
        stop()
        selected = null
        requestedLocale = null
        if (!initialized && !initialize()) return false
        val tts = engine ?: return false
        val locale = if (language == Language.KO) Locale.KOREA else Locale.US
        return try {
            val voices = tts.voices ?: run {
                invalidateEngine()
                return false
            }
            val descriptor = OfflineVoicePolicy.select(voices.map(::descriptor), locale) ?: return false
            val voice = voices.firstOrNull { it.name == descriptor.name && it.locale == descriptor.locale }
                ?: return false
            if (tts.setVoice(voice) != TextToSpeech.SUCCESS) {
                invalidateEngine()
                return false
            }
            if (!matches(tts.voice, descriptor, locale)) {
                invalidateEngine()
                return false
            }
            selected = descriptor
            requestedLocale = locale
            true
        } catch (_: RuntimeException) {
            invalidateEngine()
            false
        }
    }

    private fun invalidateEngine() {
        val previous = engine
        engine = null
        initialized = false
        selected = null
        requestedLocale = null
        runCatching { previous?.shutdown() }
    }

    override fun speak(text: String, utteranceId: String, emit: (VoiceOutputEvent) -> Unit): Boolean {
        checkMainThread()
        if (closed || !initialized || text.isBlank() || text.length > minOf(3000, TextToSpeech.getMaxSpeechInputLength())) return false
        val tts = engine ?: return false
        val voice = selected ?: return false
        val locale = requestedLocale ?: return false
        // Preserve exact original UTF-16 offsets for range callbacks and message identity checks.
        if (!runCatching { matches(tts.voice, voice, locale) }.getOrDefault(false)) {
            invalidateEngine()
            return false
        }
        stop()
        val internalId = "local-${++sequence}-$utteranceId"
        val pending = Utterance(text.length, emit)
        utterances[internalId] = pending
        if (!requestFocus()) {
            utterances.remove(internalId)
            return false
        }
        if (utterances[internalId] !== pending) return false
        return try {
            // Recheck after acquiring focus too; never repair a changed voice via a default fallback.
            if (!matches(tts.voice, voice, locale) || tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), internalId) != TextToSpeech.SUCCESS) {
                utterances.remove(internalId)
                releaseFocus()
                invalidateEngine()
                false
            } else true
        } catch (_: RuntimeException) {
            utterances.remove(internalId)
            releaseFocus()
            invalidateEngine()
            false
        }
    }

    override fun stop() {
        checkMainThread()
        val stopped = utterances.values.toList()
        // Remove before stop: an engine may invoke terminal callbacks synchronously or much later.
        utterances.clear()
        runCatching { engine?.stop() }
        releaseFocus()
        stopped.forEach { it.emit(VoiceOutputEvent.Failed) }
    }

    override fun close() {
        checkMainThread()
        if (closed) return
        closed = true
        stop()
        val pending = initializing
        initializing = null
        if (pending?.isActive == true) pending.resume(false)
        runCatching { engine?.shutdown() }
        engine = null
        initialized = false
        selected = null
        requestedLocale = null
    }

    private suspend fun initialize(): Boolean = suspendCancellableCoroutine { continuation ->
        val previous = initializing
        initializing = null
        if (previous?.isActive == true) previous.resume(false)
        runCatching { engine?.shutdown() }
        engine = null
        initialized = false
        initializing = continuation
        continuation.invokeOnCancellation {
            main.post {
                if (initializing === continuation) {
                    initializing = null
                    runCatching { engine?.shutdown() }
                    engine = null
                    initialized = false
                }
            }
        }
        try {
            // Never access engine from the constructor callback before assignment completes.
            engine = TextToSpeech(context) { status ->
                main.post {
                    if (initializing !== continuation || !continuation.isActive) return@post
                    val tts = engine
                    val ready = status == TextToSpeech.SUCCESS && tts != null && runCatching {
                        tts.setAudioAttributes(attributes) == TextToSpeech.SUCCESS &&
                            tts.setOnUtteranceProgressListener(listener) == TextToSpeech.SUCCESS
                    }.getOrDefault(false)
                    initializing = null
                    initialized = ready
                    if (!ready) {
                        runCatching { tts?.shutdown() }
                        engine = null
                    }
                    continuation.resume(ready)
                }
            }
        } catch (_: RuntimeException) {
            initializing = null
            engine = null
            if (continuation.isActive) continuation.resume(false)
        }
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = dispatch(utteranceId, VoiceOutputEvent.Started)
        override fun onDone(utteranceId: String?) = terminal(utteranceId, VoiceOutputEvent.Finished)
        @Deprecated("Android legacy callback")
        override fun onError(utteranceId: String?) = terminal(utteranceId, VoiceOutputEvent.Failed)
        override fun onError(utteranceId: String?, errorCode: Int) {
            if (errorCode == TextToSpeech.ERROR_SERVICE) main.post {
                if (utterances.containsKey(utteranceId)) invalidateEngine()
            }
            terminal(utteranceId, VoiceOutputEvent.Failed)
        }
        override fun onStop(utteranceId: String?, interrupted: Boolean) = terminal(utteranceId, VoiceOutputEvent.Failed)
        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            main.post {
                val pending = utterances[utteranceId] ?: return@post
                if (start >= 0 && end >= start && end <= pending.length) pending.emit(VoiceOutputEvent.Range(start, end))
            }
        }
        override fun onAudioAvailable(utteranceId: String?, audio: ByteArray?) {
            // Only the count crosses to the main thread; raw PCM is never retained or exposed.
            val count = audio?.size ?: 0
            if (count > 0) dispatch(utteranceId, VoiceOutputEvent.AudioGenerated(count))
        }
    }

    private fun dispatch(id: String?, event: VoiceOutputEvent) {
        main.post { utterances[id]?.emit?.invoke(event) }
    }

    private fun terminal(id: String?, event: VoiceOutputEvent) {
        main.post {
            val pending = utterances.remove(id) ?: return@post
            if (utterances.isEmpty()) releaseFocus()
            pending.emit(event)
        }
    }

    private fun requestFocus(): Boolean {
        val manager = audioManager ?: return false
        val generation = ++focusGeneration
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setAcceptsDelayedFocusGain(false)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ change ->
                if (generation == focusGeneration && change < 0) stop()
            }, main)
            .build()
        focus = request
        return if (runCatching { manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED }.getOrDefault(false)) {
            true
        } else {
            releaseFocus()
            false
        }
    }

    private fun releaseFocus() {
        val previous = focus
        focus = null
        focusGeneration++
        if (previous != null) runCatching { audioManager?.abandonAudioFocusRequest(previous) }
    }

    private fun descriptor(voice: Voice) = OfflineVoiceDescriptor(voice.name, voice.locale,
        voice.isNetworkConnectionRequired, !voice.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))

    private fun matches(actual: Voice?, expected: OfflineVoiceDescriptor, locale: Locale): Boolean =
        actual != null && actual.name == expected.name && actual.locale == expected.locale &&
            actual.locale.language == locale.language && !actual.isNetworkConnectionRequired &&
            !actual.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)

    private fun checkMainThread() = check(Looper.myLooper() == Looper.getMainLooper()) { "Local TTS must run on the main thread" }
}
