package com.aislebyte.mira.voice

import com.aislebyte.core.Language
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

sealed interface VoiceInputEvent {
    data object Ready : VoiceInputEvent
    data object EndOfSpeech : VoiceInputEvent
    data class Result(val text: String) : VoiceInputEvent
    data object Failed : VoiceInputEvent
}
sealed interface VoiceOutputEvent {
    data object Started : VoiceOutputEvent
    data class Range(val start: Int, val end: Int) : VoiceOutputEvent
    data class AudioGenerated(val bytes: Int) : VoiceOutputEvent
    data object Finished : VoiceOutputEvent
    data object Failed : VoiceOutputEvent
}
/** All methods and callbacks run on the app's main thread. No raw audio is exposed. */
interface LocalSpeechInput {
    fun serviceAvailable(): Boolean
    suspend fun supports(language: Language): Boolean
    fun start(language: Language, emit: (VoiceInputEvent) -> Unit): Boolean
    fun cancel()
    fun close()
}
enum class VoiceReadiness { READY, UNAVAILABLE, TIMED_OUT }

/** prepare/speak succeed only for an installed, non-network voice matching the language. */
interface LocalSpeechOutput {
    suspend fun prepareEngine(language: Language): Boolean
    suspend fun checkReadiness(language: Language): VoiceReadiness = try {
        withTimeoutOrNull(10_000L) {
            if (prepareEngine(language)) VoiceReadiness.READY else VoiceReadiness.UNAVAILABLE
        } ?: VoiceReadiness.TIMED_OUT
    } catch (e: CancellationException) {
        throw e
    } catch (_: RuntimeException) {
        VoiceReadiness.UNAVAILABLE
    }

    suspend fun prepare(language: Language): Boolean = checkReadiness(language) == VoiceReadiness.READY
    fun speak(text: String, utteranceId: String, emit: (VoiceOutputEvent) -> Unit): Boolean
    fun stop()
    fun close()
}
