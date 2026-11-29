package com.aislebyte.mira.rooms

import com.aislebyte.mira.ui.MiraCopy

internal fun roomLabel(room: ConversationRoom, position: Int, t: MiraCopy): String =
    room.title ?: if (room.id == DEFAULT_ROOM) t("기본 대화", "Main conversation")
    else t("대화 " + (position + 1), "Conversation " + (position + 1))

private val whitespaceCollapse = Regex("""\s+""")

/**
 * Builds a concise chat-list title from the first user message.
 * Callers must only apply this when `consent.history` is enabled so unsaved chat text
 * is never persisted to the room index.
 */
internal fun autoRoomTitleFromMessage(text: String, maxChars: Int = 28): String? {
    val clean = text.trim().replace(whitespaceCollapse, " ")
    if (clean.isEmpty() || clean.startsWith("/")) return null
    if (clean.length <= maxChars) return clean
    val slice = clean.take(maxChars)
    val wordBoundary = slice.lastIndexOf(' ')
    val base = if (wordBoundary >= maxChars / 2) slice.substring(0, wordBoundary) else slice.dropLast(1)
    return base.trimEnd() + "…"
}
