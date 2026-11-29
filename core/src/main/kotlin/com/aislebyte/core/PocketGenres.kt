package com.aislebyte.core

enum class PocketGenre(val ko: String, val en: String, internal val korean: Regex, internal val english: Regex) {
    STORY("대화형 모험", "Dialogue adventure", Regex("""(?:대화형|선택형)\s*(?:모험|추리|스토리)"""),
        Regex("""\b(?:dialogue adventure|branching (?:adventure|story)|interactive fiction|choose[- ]your[- ]own[- ]adventure)\b""", RegexOption.IGNORE_CASE)),
    QUIZ("객관식 퀴즈", "Trivia quiz", Regex("""퀴즈"""), Regex("""\b(?:quiz(?:zes)?|trivia)\b""", RegexOption.IGNORE_CASE)),
    ESCAPE("방탈출", "Escape room", Regex("""방\s*탈출"""), Regex("""\bescape rooms?\b""", RegexOption.IGNORE_CASE)),
    PLATFORM("플랫포머", "Platformer", Regex("""플랫포머|플랫폼\s*점프|점프\s*러너"""), Regex("""\bplatformers?\b""", RegexOption.IGNORE_CASE)),
    SURVIVOR("뱀서라이크", "Survivor", Regex("""뱀서(?:라이크)?|뱀파이어\s*서바이버(?:즈)?"""),
        Regex("""\b(?:survivors?[ -]?like|vampire survivors?|survivor)\b""", RegexOption.IGNORE_CASE)),
    DUEL("턴제 전투", "Turn-based battle", Regex("""턴\s*제(?:\s*(?:전투|배틀|RPG))?""", RegexOption.IGNORE_CASE),
        Regex("""\bturn[ -]based(?: (?:battle|duel|rpg))?\b""", RegexOption.IGNORE_CASE)),
    LIGHTS("불 끄기 퍼즐", "Lights Out puzzle", Regex("""불\s*끄기(?:\s*퍼즐)?|퍼즐"""),
        Regex("""\blights out(?: puzzle)?\b|\bpuzzle\b""", RegexOption.IGNORE_CASE)),
}

internal fun normalizeGenreNames(text: String): String = PocketGenre.entries.fold(text) { result, genre ->
    result.replace(genre.korean, "게임").replace(genre.english, "game")
}

// A genre mentioned as inspiration stays in free creation unless the player
// explicitly asks for its native controls.
fun requestedPocketControlMode(theme: String): PocketGenre? {
    val genre = requestedPocketGenre(theme) ?: return null
    val korean = genre.korean.findAll(theme).any { theme.substring(it.range.last + 1).trimStart().startsWith("모드") }
    val english = genre.english.findAll(theme).any { Regex("""^\s+mode\b""", RegexOption.IGNORE_CASE)
        .containsMatchIn(theme.substring(it.range.last + 1)) }
    return genre.takeIf { it == PocketGenre.QUIZ || it == PocketGenre.STORY || korean || english }
}

fun requestedPocketGenre(theme: String): PocketGenre? = PocketGenre.entries.singleOrNull {
    it.korean.containsMatchIn(theme) || it.english.containsMatchIn(theme)
}

class ArcadeDesign internal constructor(
    val genre: PocketGenre, val title: String, val hero: String, val target: String, val pattern: List<Int>,
)

fun arcadeDesignPrompt(genre: PocketGenre, theme: String, ko: Boolean): String {
    val rule = when (genre) {
        PocketGenre.PLATFORM -> "Auto-running platformer. Target names the far destination. Digits 1..3 are successive gap widths."
        PocketGenre.SURVIVOR -> "Three-lane survival with automatic fire. Target names an enemy. Digits 1..3 are incoming enemy lanes."
        PocketGenre.DUEL -> "Turn-based duel. Target names your opponent. Digits mean 1 quick strike, 2 heavy strike, 3 rest."
        PocketGenre.LIGHTS -> "3x3 Lights Out puzzle. Name a themed switch and what it powers. Digits 1..9 select switches to scramble."
        PocketGenre.ESCAPE, PocketGenre.QUIZ, PocketGenre.STORY -> error("Not an arcade genre")
    }
    return """
        Design a tiny game in ${if (ko) "Korean" else "English"} using this theme: ${theme.take(240).replace(Regex("""\s+"""), " ")}
        $rule Choose a pattern suited to the request. Return only these four plain text lines:
        ${genre.name}
        Short game title
        Hero or switch name|Target name
        Six digits without spaces, with at least two different digits
    """.trimIndent()
}

fun parseArcadeDesign(genre: PocketGenre, raw: String): ArcadeDesign? {
    if (genre in setOf(PocketGenre.ESCAPE, PocketGenre.QUIZ, PocketGenre.STORY) || raw.length > 360) return null
    val lines = normalizedDesignLines(raw, genre.name)
    if (lines.size != 4 || lines[0] != genre.name || !plainField(lines[1], 48) || '|' in lines[1]) return null
    val names = lines[2].split('|').map(String::trim)
    if (names.size != 2 || names.any { !plainField(it, 24) } || names[0].equals(names[1], true)) return null
    val digits = lines[3].filterNot(Char::isWhitespace)
    val max = if (genre == PocketGenre.LIGHTS) '9' else '3'
    if (digits.length != 6 || digits.any { it !in '1'..max } || digits.toSet().size < 2) return null
    val pattern = digits.map(Char::digitToInt)
    if (genre == PocketGenre.LIGHTS && puzzleBoard(pattern) == 0) return null
    return ArcadeDesign(genre, lines[1], names[0], names[1], pattern)
}

fun flipLight(board: Int, index: Int): Int {
    if (index !in 0..8) return board
    var result = board
    for (i in 0..8) {
        if (kotlin.math.abs(i / 3 - index / 3) + kotlin.math.abs(i % 3 - index % 3) <= 1)
            result = result xor (1 shl i)
    }
    return result
}
fun puzzleBoard(pattern: List<Int>): Int = pattern.fold(0) { board, digit -> flipLight(board, digit - 1) }

enum class DuelMove { ATTACK, GUARD, RECOVER }
data class DuelState(val hp: Int = 6, val enemy: Int = 8, val turn: Int = 0) {
    fun act(move: DuelMove, pattern: List<Int>): DuelState {
        if (hp == 0 || enemy == 0) return this
        val intent = pattern[turn % pattern.size]
        val incoming = listOf(1, 3, 0)[intent - 1]
        val hit = when (move) {
            DuelMove.ATTACK -> if (intent == 3) 4 else 2
            DuelMove.GUARD -> if (incoming > 0) 1 else 0
            DuelMove.RECOVER -> 0
        }
        val remaining = (enemy - hit).coerceAtLeast(0)
        val damage = if (remaining == 0 || move == DuelMove.GUARD) 0 else incoming
        val health = (hp + (if (move == DuelMove.RECOVER) 2 else 0)).coerceAtMost(6)
        return DuelState((health - damage).coerceAtLeast(0), remaining, turn + 1)
    }
}

// Distances are in simulation ticks. Five solid columns before each 1..3-column gap
// always leave space to land before the next jump.
class JumpTrack(pattern: List<Int>) {
    val gaps: Set<Int>
    val finish: Int
    init {
        val holes = mutableSetOf<Int>()
        var position = 0
        for (width in pattern) {
            position += 5
            repeat(width) { holes += position++ }
        }
        gaps = holes
        finish = position + 4
    }
}
data class RunnerState(val x: Int = 0, val air: Int = 0, val lost: Boolean = false) {
    fun jump() = if (!lost && air == 0) copy(air = 5) else this
    fun tick(track: JumpTrack): RunnerState {
        if (lost || x >= track.finish) return this
        val nextAir = (air - 1).coerceAtLeast(0)
        return RunnerState(x + 1, nextAir, nextAir == 0 && x + 1 in track.gaps)
    }
}

data class Foe(val lane: Int, val distance: Int)
enum class WaveUpgrade { RAPID_FIRE, SHIELD }
data class WaveState(
    val lane: Int = 1, val time: Int = 0, val hp: Int = 2, val kills: Int = 0,
    val foes: List<Foe> = emptyList(), val shot: Boolean = false, val upgrade: WaveUpgrade? = null,
) {
    val finished get() = hp == 0 || time >= END
    val choosingUpgrade get() = !finished && upgrade == null && (kills >= 2 || time >= END / 2)
    fun equip(choice: WaveUpgrade) = if (!choosingUpgrade) this
        else copy(upgrade = choice, hp = if (choice == WaveUpgrade.SHIELD) hp + 1 else hp)
    fun move(offset: Int) = if (finished || choosingUpgrade) this else copy(lane = (lane + offset).coerceIn(0, 2))
    fun tick(pattern: List<Int>): WaveState {
        if (finished || choosingUpgrade) return this
        val incoming = foes.map { it.copy(distance = it.distance - 1) }.toMutableList()
        if (time % 5 == 0 && time < END - 8) incoming += Foe(pattern[(time / 5) % pattern.size] - 1, 7)
        val reload = if (upgrade == WaveUpgrade.RAPID_FIRE) 5 else 9
        val target = if (time % reload == 0) incoming.filter { it.lane == lane }.minByOrNull { it.distance } else null
        if (target != null) incoming.remove(target)
        val hits = incoming.count { it.distance <= 0 && it.lane == lane }
        return copy(time = time + 1, hp = (hp - hits).coerceAtLeast(0), foes = incoming.filter { it.distance > 0 },
            kills = kills + (if (target != null) 1 else 0), shot = target != null)
    }
    companion object { const val END = 108 }
}
