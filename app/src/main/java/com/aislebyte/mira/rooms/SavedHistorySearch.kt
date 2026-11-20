package com.aislebyte.mira.rooms

import com.aislebyte.core.Role
import java.text.Normalizer

internal const val MAX_HISTORY_QUERY_LENGTH = 120
internal const val ROOM_HISTORY_SEARCH_LIMIT = 20

internal data class SavedMessageHit(val id: String, val role: Role, val excerpt: String)
internal data class ConversationSearchHit(val room: ConversationRoom, val position: Int, val message: SavedMessageHit)
internal data class ConversationSearchResults(val hits: List<ConversationSearchHit>, val failedRooms: Int)
internal data class HistoryDestination(val roomId: String, val messageId: String)

internal fun historyExcerpt(text: String, query: String): String? {
    val trimmed = query.trim()
    if (trimmed.isEmpty() || trimmed.length > MAX_HISTORY_QUERY_LENGTH) return null
    val body = Normalizer.normalize(text, Normalizer.Form.NFKC)
    val term = Normalizer.normalize(trimmed, Normalizer.Form.NFKC)
    if (term.isBlank() || term.length > MAX_HISTORY_QUERY_LENGTH) return null
    val match = body.indexOf(term, ignoreCase = true)
    if (match == -1) return null

    var start = (match - 36).coerceAtLeast(0)
    var end = (match + term.length + 54).coerceAtMost(body.length)
    if (body[start].isLowSurrogate()) start--
    if (end < body.length && body[end].isLowSurrogate()) end++
    val content = body.substring(start, end).trim()
    return (if (start == 0) "" else "…") + content + (if (end == body.length) "" else "…")
}
