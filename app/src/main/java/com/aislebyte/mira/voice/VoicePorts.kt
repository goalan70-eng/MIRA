package com.aislebyte.mira.voice

import com.aislebyte.core.Language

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
/** prepare/speak succeed only for an installed, non-network voice matching the language. */
interface LocalSpeechOutput {
    suspend fun prepare(language: Language): Boolean
    fun speak(text: String, utteranceId: String, emit: (VoiceOutputEvent) -> Unit): Boolean
    fun stop()
    fun close()
}
