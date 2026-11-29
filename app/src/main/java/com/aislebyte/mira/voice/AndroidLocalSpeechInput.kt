package com.aislebyte.mira.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import com.aislebyte.core.Language
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Uses only Android's explicitly on-device recognizer; never requests a model download. */
class AndroidLocalSpeechInput(context: Context) : LocalSpeechInput {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var closed = false
    private var generation = 0L
    private var activeRecognizer: SpeechRecognizer? = null
    private val installedLanguages = mutableMapOf<Language, String>()
    private val probes = mutableMapOf<SpeechRecognizer, () -> Unit>()

    override fun serviceAvailable(): Boolean {
        checkMainThread()
        if (closed) return false
        return try {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        } catch (_: RuntimeException) {
            false
        }
    }

    override suspend fun supports(language: Language): Boolean {
        checkMainThread()
        installedLanguages.remove(language)
        if (!serviceAvailable()) return false
        // Android 12/12L expose service availability, but no installed-language query.
        // An unsupported language can still fail at start or through onError on these versions.
        if (Build.VERSION.SDK_INT < 33) return true
        return withTimeoutOrNull(SUPPORT_TIMEOUT_MS) { queryInstalledLanguage(language) } ?: false
    }

    @RequiresApi(33)
    private suspend fun queryInstalledLanguage(language: Language): Boolean = suspendCancellableCoroutine { continuation ->
        val probe = try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } catch (_: RuntimeException) {
            continuation.resume(false)
            return@suspendCancellableCoroutine
        }
        var finished = false
        fun finish(tag: String?) {
            checkMainThread()
            if (finished) return
            finished = true
            probes.remove(probe)
            destroy(probe)
            if (continuation.isActive) {
                if (tag != null && !closed) installedLanguages[language] = tag
                continuation.resume(tag != null && !closed)
            }
        }
        probes[probe] = { finish(null) }
        continuation.invokeOnCancellation { onMain { finish(null) } }
        if (!continuation.isActive || closed) {
            finish(null)
            return@suspendCancellableCoroutine
        }
        try {
            probe.checkRecognitionSupport(recognitionIntent(language), context.mainExecutor, object : RecognitionSupportCallback {
                override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                    finish(selectInstalledSpeechTag(language.tag(), recognitionSupport.installedOnDeviceLanguages))
                }
                override fun onError(error: Int) { finish(null) }
            })
        } catch (_: RuntimeException) {
            finish(null)
        }
    }

    override fun start(language: Language, emit: (VoiceInputEvent) -> Unit): Boolean {
        checkMainThread()
        cancel()
        if (!AndroidMicrophoneAccess.canRecord(context) || !serviceAvailable()) return false
        // API 33+ must first prove that this exact language model is already installed.
        if (Build.VERSION.SDK_INT >= 33 && language !in installedLanguages) return false
        val recognizer = try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } catch (_: RuntimeException) {
            return false
        }
        activeRecognizer = recognizer
        val token = generation
        fun current(): Boolean = !closed && token == generation && activeRecognizer === recognizer
        fun finish(event: VoiceInputEvent) {
            if (!current()) return
            cancel()
            emit(event)
        }
        try {
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (current()) emit(VoiceInputEvent.Ready)
                }
                override fun onEndOfSpeech() {
                    if (current()) emit(VoiceInputEvent.EndOfSpeech)
                }
                override fun onResults(results: Bundle?) {
                    if (!current()) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.takeIf { it.isNotBlank() }
                    finish(if (text == null) VoiceInputEvent.Failed else VoiceInputEvent.Result(text))
                }
                override fun onError(error: Int) { finish(VoiceInputEvent.Failed) }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recognizer.startListening(recognitionIntent(language))
            return true
        } catch (_: RuntimeException) {
            cancel()
            return false
        }
    }

    override fun cancel() {
        checkMainThread()
        generation++
        val previous = activeRecognizer
        activeRecognizer = null
        if (previous != null) {
            try { previous.cancel() } catch (_: RuntimeException) { /* Release below even if cancellation fails. */ }
            destroy(previous)
        }
    }

    override fun close() {
        checkMainThread()
        closed = true
        cancel()
        installedLanguages.clear()
        probes.values.toList().forEach { it() }
    }

    private fun recognitionIntent(language: Language) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, installedLanguages[language] ?: language.tag())
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    }

    private fun Language.tag(): String = when (this) {
        Language.KO -> "ko-KR"
        Language.EN -> "en-US"
    }

    private fun destroy(recognizer: SpeechRecognizer) {
        checkMainThread()
        try { recognizer.destroy() } catch (_: RuntimeException) { /* No transcript or audio is logged. */ }
    }

    private fun onMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else main.post { action() }
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Local speech input requires the main thread" }
    }

    private companion object { const val SUPPORT_TIMEOUT_MS = 5_000L }
}

internal fun selectInstalledSpeechTag(preferred: String, installed: List<String>): String? {
    val requested = java.util.Locale.forLanguageTag(preferred)
    val eligible = installed.map { java.util.Locale.forLanguageTag(it.replace('_', '-')) }
        .filter { it.language == requested.language }
    return (eligible.firstOrNull { it == requested } ?: eligible.firstOrNull())?.toLanguageTag()
}
