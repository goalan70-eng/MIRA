package com.aislebyte.core

data class PocketQuestion(val prompt: String, val choices: List<String>, val answer: Int, val explanation: String)
data class PocketQuiz(val title: String, val questions: List<PocketQuestion>)

internal fun pocketQuizPrompt(theme: String, ko: Boolean) = """
    Host a short trivia game as MIRA in ${if (ko) "Korean" else "English"}.
    Write a short title on the first line. Then write three different questions, one per line.
    Each question line has six fields separated by | in this exact order:
    Question|Choice A|Choice B|Choice C|Correct number from 1 to 3|Brief explanation
    Use three distinct choices and exactly one correct answer. Vary the correct position.
    No markdown or numbering outside the fields. Use concise plain text.
    Player's game brief: ${theme.take(240).replace(Regex("""\s+"""), " ")}
""".trimIndent()

internal fun parsePocketQuiz(raw: String): PocketQuiz? {
    if (raw.length > 2400) return null
    val rows = normalizedDesignLines(raw)
    if (rows.size != 4 || !plainField(rows.first(), 60) || '|' in rows.first()) return null
    val questions = rows.drop(1).map { line ->
        val fields = line.split('|').map(String::trim)
        if (fields.size != 6 || !plainField(fields[0], 180) || !plainField(fields[5], 180)) return null
        val choices = fields.subList(1, 4)
        if (choices.any { !plainField(it, 80) } || choices.distinctBy { it.lowercase() }.size != 3) return null
        val answer = fields[4].removeSuffix("번").trim().singleOrNull()?.digitToIntOrNull()?.takeIf { it in 1..3 } ?: return null
        PocketQuestion(fields[0], choices, answer - 1, fields[5])
    }
    if (questions.distinctBy { it.prompt.lowercase() }.size != questions.size) return null
    return PocketQuiz(rows.first(), questions)
}
