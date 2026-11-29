package com.aislebyte.core

/** Presentation normalization only. Callers still validate their own protocol. */
object ModelReplyText {
    private val fenced = Regex("""\A```[a-zA-Z0-9_-]*[ \t]*\r?\n([\s\S]*?)\r?\n?[ \t]*```\z""")
    private val itemPrefix = Regex("""^(?:[-•*]\s+|\d+[.)]\s+)""")

    fun unwrap(text: String): String {
        val trimmed = text.trim()
        return fenced.matchEntire(trimmed)?.groupValues?.get(1)?.trim() ?: trimmed
    }

    fun rows(text: String): List<String> = unwrap(text).lineSequence()
        .map { it.trim().replaceFirst(itemPrefix, "").trim() }
        .filter { it.isNotEmpty() }.toList()
}

data class ModelSuggestions<T>(val value: T, val complete: Boolean)
