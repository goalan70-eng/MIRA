package com.aislebyte.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DirectedGame(val art: LayerTrace, val content: PocketCreation) : PocketCreation
data class GameScenes(val title: String, val scenes: List<GameScene>)
data class GameScene(val line: String, val art: LayerTrace?, val choices: List<GameChoice>)
data class GameChoice(val label: String, val target: Int, val points: Int)

private fun parseArt(line: String): LayerTrace? {
    val parts = line.split('|').map(String::trim)
    if (parts.size != 3 || parts.first() != "ART") return null
    return LayerTrace.parse(parts[1], parts[2])
}

private fun parseGameScenes(body: String): GameScenes? {
    val rows = normalizedDesignLines(body)
    if (rows.size !in 6..54 || !plainField(rows.first(), 60) || '|' in rows.first()) return null
    val scenes = mutableListOf<GameScene>()
    var i = 1
    while (i < rows.size) {
        val head = rows[i++].split('|').map(String::trim)
        if (scenes.size == 8 || head.size != 3 || head[1] != scenes.size.toString() ||
            !plainField(head[2], 200) || head[0] !in setOf("NODE","END")) return null
        val art = if (rows.getOrNull(i)?.split('|')?.firstOrNull()?.trim() == "ART") parseArt(rows[i++]) ?: return null else null
        val choices = mutableListOf<GameChoice>()
        while (rows.getOrNull(i)?.split('|')?.firstOrNull()?.trim() == "PICK") {
            val parts = rows[i++].split('|').map(String::trim)
            if (parts.size != 4 || choices.size == 4 || !plainField(parts[1], 80)) return null
            val target = parts[2].toIntOrNull()?.takeIf { it in 0..7 } ?: return null
            val score = parts[3].toIntOrNull()?.takeIf { it in -3..3 } ?: return null
            choices += GameChoice(parts[1], target, score)
        }
        if (head[0] == "END" && choices.isNotEmpty() || head[0] == "NODE" && choices.size < 2 ||
            choices.distinctBy { it.label.lowercase() }.size != choices.size) return null
        scenes += GameScene(head[2], art, choices)
    }
    if (scenes.count { it.choices.isEmpty() } < 2) return null
    val visited = mutableSetOf<Int>()
    val path = mutableSetOf<Int>()
    fun validate(id: Int): Boolean {
        if (id !in scenes.indices || id in path) return false
        if (id in visited) return true
        path += id
        if (scenes[id].choices.any { !validate(it.target) }) return false
        path -= id
        visited += id
        return true
    }
    if (!validate(0) || visited.size != scenes.size) return null
    return GameScenes(rows.first(), scenes)
}

private fun formats(brief: String, genre: PocketGenre?): List<String> = when (genre) {
    PocketGenre.STORY -> listOf("SCENES")
    null -> if (actionMotionHint(brief) != null) listOf("FIELD") else listOf("SCENES", "RULES", "FIELD", "QUIZ")
    else -> listOf(genre.name)
}

private val sceneLanguage = """
    SCENES body: first line a short game title. Then design 3..8 numbered scenes in order from 0.
    NODE|id|MIRA's dialogue, clue, riddle or challenge
    Then give 2..4 choices, each as PICK|short player action|later scene id|points from -3 to 3.
    END|id|consequence is an ending with no choices. Create at least two reachable endings.
    After any NODE or END you may add one ART line before its choices to illustrate that scene.
    Every scene must be reachable from 0. Branches may merge, but every choice goes forward.
    Invent the objective and consequences. Combine interrogation, quiz and narrative freely.
""".trimIndent()

fun parseDirectedGame(raw: String, brief: String, genre: PocketGenre?): DirectedGame? {
    if (raw.length !in 1..12000) return null
    val lines = normalizedDesignLines(raw, "FORMAT")
    if (lines.size < 4) return null
    val header = lines[0].split('|').map(String::trim)
    if (header.size != 2 || header[0] != "FORMAT") return null
    val format = formats(brief, genre).firstOrNull { header[1] == it } ?: return null
    val art = parseArt(lines[1]) ?: return null
    val body = lines.drop(2).joinToString("\n")
    val content = when (format) {
        "SCENES" -> parseGameScenes(body)?.let(PocketCreation::Scenes)
        "RULES" -> parseInventedGame(body)?.let(PocketCreation::Rules)
        "FIELD" -> parseInventedField(body, actionMotionHint(brief), requiresPush(brief))?.let(PocketCreation::Field)
        "QUIZ" -> parsePocketQuiz(body)?.let(PocketCreation::Quiz)
        "ESCAPE" -> parseEscapeGame(body)?.let(PocketCreation::Escape)
        else -> genre?.let { parseArcadeDesign(it, body) }?.let(PocketCreation::Arcade)
    } ?: return null
    return DirectedGame(art, content)
}

suspend fun directPocketGame(brief: String, ko: Boolean, genre: PocketGenre?, generate: suspend (String) -> String): DirectedGame? {
    if (brief.isBlank() || brief.length > 240) return null
    val allowed = formats(brief, genre)
    val prompt = buildString {
        appendLine("Direct a playable miniature game in ${if (ko) "Korean" else "English"}. Invent its content and mechanics.")
        appendLine("Player brief: ${brief.replace(Regex("""\s+"""), " ")}")
        appendLine("Output only a game plan. Line 1: FORMAT|kind where kind is one of ${allowed.joinToString()}.")
        appendLine("Line 2: ART|ink|path. Design a thematic symbol. Ink is ICE, RUST or ASH. Path uses 2 to 8 distinct consecutive points such as 0X9P5X1P10X9. Coordinates are integers 0..10.")
        appendLine("After those two lines, output just the body of the chosen format. Format instructions:")
        for (format in allowed) appendLine(when (format) {
            "SCENES" -> sceneLanguage
            "FIELD" -> fieldDesignPrompt(brief, ko, actionMotionHint(brief))
            "RULES" -> inventedGamePrompt(brief, ko)
            "QUIZ" -> pocketQuizPrompt(brief, ko)
            "ESCAPE" -> escapeDesignPrompt(brief, ko)
            else -> arcadeDesignPrompt(requireNotNull(genre), brief, ko)
        })
    }
    repeat(2) { attempt ->
        val raw = generate(if (attempt == 0) prompt else prompt + "\nThe previous plan failed validation. Recheck the header, body format, choices and reachable endings.")
        withContext(Dispatchers.Default) { parseDirectedGame(raw, brief, genre) }?.let { return it }
    }
    return null
}
