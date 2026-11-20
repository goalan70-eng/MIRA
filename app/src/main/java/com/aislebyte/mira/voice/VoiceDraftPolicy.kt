package com.aislebyte.mira.voice

/** Keep both originals intact; the limit matches the chat composer's UTF-16 length limit. */
object VoiceDraftPolicy {
    fun append(draft: String, transcript: String): String? {
        if (transcript.isBlank()) return null
        val separator = if (draft.isEmpty() || draft.last().isWhitespace()) "" else "\n"
        if (draft.length.toLong() + separator.length + transcript.length > 1000) return null
        return draft + separator + transcript
    }
}
