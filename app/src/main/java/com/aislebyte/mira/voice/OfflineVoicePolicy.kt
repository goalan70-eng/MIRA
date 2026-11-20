package com.aislebyte.mira.voice

import java.util.Locale

/** Android-free metadata; never contains input text or generated audio. */
data class OfflineVoiceDescriptor(
    val name: String,
    val locale: Locale,
    val networkRequired: Boolean,
    val installed: Boolean,
)

object OfflineVoicePolicy {
    fun select(voices: List<OfflineVoiceDescriptor>, requested: Locale): OfflineVoiceDescriptor? =
        voices.asSequence()
            .filter { !it.networkRequired && it.installed && it.locale.language == requested.language }
            .sortedWith(compareBy<OfflineVoiceDescriptor> { it.locale.country != requested.country }.thenBy { it.name })
            .firstOrNull()
}
