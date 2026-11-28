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
        val correction = if (attempt == 0) "" else "\nThe last design failed validation. Rebuild it. Check fields, bounds and achievable victory."
        val raw = generate(prompt + correction)
        val result = when (selected) {
            null -> withContext(Dispatchers.Default) {
                when {
                    raw.trimStart().startsWith("FIELD") -> parseInventedField(raw, motion, requiresPush(theme))?.let(PocketCreation::Field)
                    motion == null -> parseInventedGame(raw)?.let(PocketCreation::Rules)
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
