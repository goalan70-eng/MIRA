package com.aislebyte.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface PocketCreation {
    class Scenes(val design: GameScenes) : PocketCreation
    class Story(val design: DialogueAdventure) : PocketCreation
    class Quiz(val design: PocketQuiz) : PocketCreation
    class Field(val design: InventedField) : PocketCreation
    class Rules(val design: InventedGame) : PocketCreation
    class Arcade(val design: ArcadeDesign) : PocketCreation
    class Escape(val design: EscapeGame) : PocketCreation
}

/**
 * Strips optional outer markdown code fences, normalizes line endings, trims each line,
 * and drops empty separator lines without mutating field text.
 */
internal fun normalizedDesignLines(raw: String, expectedHeader: String? = null): List<String> {
    var lines = raw.replace("\r\n", "\n").replace('\r', '\n').trim().lines().map(String::trim)
    val fenceStart = lines.indexOfFirst { it.startsWith("```") }
    if (fenceStart >= 0) {
        val afterStart = lines.drop(fenceStart + 1)
        val fenceEnd = afterStart.indexOfFirst { it.startsWith("```") }
        lines = if (fenceEnd >= 0) afterStart.take(fenceEnd) else afterStart
    }
    val nonBlank = lines.filter { it.isNotEmpty() }
    if (expectedHeader != null) {
        val start = nonBlank.indexOfFirst {
            it == expectedHeader || it.startsWith("$expectedHeader|") || it.startsWith("$expectedHeader |")
        }
        if (start in 1..2) return nonBlank.drop(start)
    }
    return nonBlank
}

// Free creation accepts only model-authored rules. A native control mode, when
// selected, also requires a fresh matching design and never serves as a fallback.
suspend fun createPocketGame(
    theme: String, ko: Boolean, selected: PocketGenre?, generate: suspend (String) -> String,
): PocketCreation? {
    if (theme.isBlank() || theme.length > 240) return null
    val motion = if (selected == null) actionMotionHint(theme) else null
    val formatPrompt = when (selected) {
        null -> if (motion != null) fieldDesignPrompt(theme, ko, motion) else
            "Choose ONE format for this request: FIELD for movement, RULES for decisions.\n" +
                fieldDesignPrompt(theme, ko, null) + "\nAlternatively for a turn-based game:\n" + inventedGamePrompt(theme, ko)
        PocketGenre.STORY -> adventurePrompt(theme, ko)
        PocketGenre.QUIZ -> pocketQuizPrompt(theme, ko)
        PocketGenre.ESCAPE -> escapeDesignPrompt(theme, ko)
        else -> arcadeDesignPrompt(selected, theme, ko)
    }
    val prompt = if (selected == null)
        "Make a small playable version of the requested game. Express its main player action and goal through the rules below.\n" + formatPrompt
    else formatPrompt
    repeat(2) { attempt ->
        val correction = if (attempt == 0) "" else
            "\nThe last design failed validation. Output ONLY the required plain text lines (no code fences, no blank lines, no extra text). Recheck counts, bounds, distinct choices and achievable victory."
        val raw = generate(prompt + correction)
        val result = when (selected) {
            null -> withContext(Dispatchers.Default) {
                val fieldLines = normalizedDesignLines(raw, "FIELD")
                val rulesLines = normalizedDesignLines(raw, "RULES")
                when {
                    fieldLines.firstOrNull() == "FIELD" ->
                        parseInventedField(raw, motion, requiresPush(theme))?.let(PocketCreation::Field)
                    motion == null && rulesLines.firstOrNull() == "RULES" ->
                        parseInventedGame(raw)?.let(PocketCreation::Rules)
                    motion == null ->
                        parseInventedGame(raw)?.let(PocketCreation::Rules)
                            ?: parseInventedField(raw, null, requiresPush(theme))?.let(PocketCreation::Field)
                    else -> null
                }
            }
            PocketGenre.STORY -> parseAdventure(raw)?.let(PocketCreation::Story)
            PocketGenre.QUIZ -> parsePocketQuiz(raw)?.let(PocketCreation::Quiz)
            PocketGenre.ESCAPE -> parseEscapeGame(raw)?.let(PocketCreation::Escape)
            else -> parseArcadeDesign(selected, raw)?.let(PocketCreation::Arcade)
        }
        if (result != null) return result
    }
    return null
}
