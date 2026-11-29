package com.aislebyte.core

import kotlin.random.Random

private val koGame = Regex("""(?:방\s*탈출|미니\s*게임|게임)(?:\s*(?:게임|으로|로|을|를|좀|하나|한\s*개))*\s*(?:만들어|제작해|시작해)(?:\s*(?:줘요?|주세요|줄래요?|볼래요?|줄\s*수\s*있(?:어|나요|을까)(?:요)?))?(?=[\s.!?~]|$)""")
private val enGame = Regex("""\b(?:make|create|start|build|generate)\s+(?:me\s+)?(?:a\s+|an\s+)?(?:[\w-]+\s+){0,6}(?:game|escape room)\b""", RegexOption.IGNORE_CASE)
// Ignore a quoted example when detecting intent, but retain the original text for generation.
private val quotedText = Regex("""“[^”]*”|‘[^’]*’|"[^"]*"|(?<![\p{L}\p{N}])'[^']*'(?![\p{L}\p{N}])|«[^»]*»""")
private val reportedRequest = Regex("""(?:만들어|제작해|시작해)\s*(?:줘요?|주세요)\s*(?:하(?:면|는|라고)|라고|라는|했(?:는데|을))""")
private val koGenreShorthand = Regex("""레이싱|카드\s*배틀|덱\s*빌[딩더]|로그라이[크트]|타워\s*디펜스|슈팅""")
private val enGenreShorthand = Regex("""\b(?:racing|card battle|deck[ -]?builder|rogue(?:like|lite)|tower defen[cs]e|shooter)(?=\s*(?:[.!?]|$)|\s+(?:game|with|where|about|set in)\b)""", RegexOption.IGNORE_CASE)
// Photo-memory requests are handled by the private gallery quiz before general games.
private val photoQuiz = Regex("""(?:사진(?:들)?|갤러리)(?:으로|로)?\s*(?:추억\s*)?퀴즈|\b(?:photo|picture|gallery)\s+(?:memory\s+)?quiz\b|\bquiz\b.*\bmy\b.*\b(?:photos|pictures|gallery)\b""", RegexOption.IGNORE_CASE)
private val askForQuiz = Regex("""퀴즈(?:를)?\s*(?:내\s*줘요?|내\s*주세요|풀자|하자)[.!?~\s]*$|^(?:please\s+)?quiz me\b""", RegexOption.IGNORE_CASE)
private val avoidGame = Regex("""(?:하지\s*마|지\s*마|말아|말고|싶지\s*않|만들어야|어떻게\s*(?:만들|제작)|\b(?:don't|do not|how (?:do|to)|did|does)\b)""", RegexOption.IGNORE_CASE)

fun isPocketGameRequest(text: String): Boolean {
    val value = text.trim()
    if (value.length !in 2..240) return false
    val unquoted = quotedText.replace(value, " ")
    if (avoidGame.containsMatchIn(unquoted) || reportedRequest.containsMatchIn(unquoted)) return false
    if (photoQuiz.containsMatchIn(unquoted)) return false
    if (askForQuiz.containsMatchIn(unquoted)) return true
    val nouns = normalizeGenreNames(unquoted)
        .replace(koGenreShorthand, "게임")
        .replace(enGenreShorthand, "game")
        .replace(Regex("""게임\s*모드(?:로)?"""), "게임")
        .replace(Regex("""\bgame\s+mode\b""", RegexOption.IGNORE_CASE), "game")
    return koGame.containsMatchIn(nouns) || enGame.containsMatchIn(nouns) || enGame.containsMatchIn(unquoted)
}

data class EscapeClue(val objectName: String, val discovery: String)
data class EscapeGame(val title: String, val rooms: List<String>, val clues: List<EscapeClue>, val order: List<Int>)

internal fun plainField(text: String, max: Int): Boolean =
    text.length in 1..max && text.any(Char::isLetterOrDigit) &&
        text.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() || it in "<>{}`" }

// Six lines. Only plain labels, descriptions and a permutation reach the game engine.
fun parseEscapeGame(raw: String): EscapeGame? {
    if (raw.length > 800) return null
    val lines = normalizedDesignLines(raw)
    if (lines.size != 6 || !plainField(lines[0], 48) || '|' in lines[0]) return null
    fun pair(line: String) = line.split('|').map(String::trim)
    val rooms = pair(lines[1])
    if (rooms.size != 2 || rooms.any { !plainField(it, 30) } || rooms[0].equals(rooms[1], true)) return null
    val clues = lines.subList(2, 5).map { line ->
        val fields = pair(line)
        if (fields.size != 2 || !plainField(fields[0], 24) || !plainField(fields[1], 90)) return null
        EscapeClue(fields[0], fields[1])
    }
    if (clues.map { it.objectName.lowercase() }.distinct().size != 3) return null
    val perm = lines[5].filterNot(Char::isWhitespace)
    if (perm.toSet() != setOf('1','2','3') || perm.length != 3) return null
    return EscapeGame(lines[0], rooms, clues, perm.map { it.digitToInt() - 1 })
}

fun escapeDesignPrompt(theme: String, ko: Boolean): String = """
    Write a tiny fictional escape game in ${if (ko) "Korean" else "English"}. Use the player's theme as inspiration.
    Return exactly six lines of plain text, no headings, numbering or markdown:
    Short title
    First room name|Second room name
    First object|What you discover when you examine it
    Second object|What you discover when you examine it
    Third object|What you discover when you examine it
    312
    Choose any permutation of 123 for the last line. First two objects are in room one, last in room two.
    Use distinct short objects. Each discovery is one vivid short sentence. The app adds digits, locks and winning rules.
    Theme: ${theme.take(240).replace(Regex("""\s+"""), " ")}
""".trimIndent()

class EscapeRound private constructor(
    val game: EscapeGame, private val digits: List<Int>, private val found: Set<Int>, val won: Boolean,
) {
    constructor(game: EscapeGame, random: Random = Random.Default) : this(game, (0..9).shuffled(random).take(3), emptySet(), false)
    val roomIndex get() = if (0 in found && 1 in found) 1 else 0
    val canUnlock get() = found.size == 3

    fun discovered(index: Int) = index in found
    fun inspect(index: Int): EscapeRound {
        if (won || index !in 0..2 || index in found || (index == 2 && roomIndex == 0)) return this
        return EscapeRound(game, digits, found + index, false)
    }
    fun mark(index: Int): Int? = if (index in found) digits[index] else null
    fun unlock(code: String): EscapeRound {
        if (won || !canUnlock || code != game.order.joinToString("") { digits[it].toString() }) return this
        return EscapeRound(game, digits, found, true)
    }
    fun guidePrompt(question: String, ko: Boolean): String {
        val visible = game.clues.indices.filter(::discovered).joinToString("\n") {
            "${game.clues[it].objectName}: ${game.clues[it].discovery} [${mark(it)}]"
        }
        return """
            You are the guide in a fictional escape game. Answer in ${if (ko) "Korean" else "English"} in one short sentence.
            Only use the visible evidence below. If it isn't known, say so. Never invent digits, actions or discoveries.
            Room: ${game.rooms[roomIndex]}
            Examined objects: $visible
            Question: ${question.take(160).replace(Regex("""\s+"""), " ")}
        """.trimIndent()
    }
}
