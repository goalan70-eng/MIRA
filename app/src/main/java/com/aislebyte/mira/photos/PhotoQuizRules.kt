package com.aislebyte.mira.photos

internal enum class QuizFocus { MIXED, DATE, PLACE }

/** Rules contain no round state, permissions, or user-authored strings. */
internal data class PhotoQuizRules(val focus: QuizFocus = QuizFocus.MIXED, val options: Int = 4) {
    init { require(options in 2..4) }

    companion object {
        val wireChoices = QuizFocus.entries.flatMap { focus -> (2..4).map { count -> "${focus.name}_$count" } }
        fun parse(raw: String?): PhotoQuizRules? {
            val choice = wireChoices.firstOrNull { raw?.trim() == "\"$it\"" || raw?.trim() == it } ?: return null
            return PhotoQuizRules(QuizFocus.valueOf(choice.substringBefore('_')), choice.last().digitToInt())
        }
    }
}
