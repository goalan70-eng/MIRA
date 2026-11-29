package com.aislebyte.core

// Only arithmetic and comparisons on game-local counters. Nothing in a design can
// access Android, the network, storage, or an expression evaluator.
enum class Meter { A, B }
enum class Compare(val sign: String) { AT_LEAST(">="), AT_MOST("<="), EXACT("=") }
data class GameCondition(val meter: Meter, val op: Compare, val threshold: Int) {
    fun matches(s: RuleState): Boolean {
        val value = if (meter == Meter.A) s.a else s.b
        return when (op) {
            Compare.AT_LEAST -> value >= threshold
            Compare.AT_MOST -> value <= threshold
            Compare.EXACT -> value == threshold
        }
    }
}

data class RuleState(val a: Int, val b: Int, val turn: Int = 0)
data class GameChange(val a: Int, val b: Int) {
    fun apply(s: RuleState) = s.copy(a = (s.a + a).coerceIn(0, 9), b = (s.b + b).coerceIn(0, 9))
}
data class InventedAction(val label: String, val gate: GameCondition?, val change: GameChange)
enum class RuleOutcome { PLAY, WON, LOST }

class InventedGame internal constructor(
    val title: String, val nameA: String, val nameB: String, val start: RuleState, val turnLimit: Int,
    val win: GameCondition, val loss: GameCondition, val interval: Int, val event: GameChange,
    val actions: List<InventedAction>,
) {
    fun enabled(state: RuleState, action: Int): Boolean = actions.getOrNull(action)?.let { it.gate?.matches(state) != false } == true

    fun outcome(s: RuleState): RuleOutcome = when {
        loss.matches(s) -> RuleOutcome.LOST
        win.matches(s) -> RuleOutcome.WON
        s.turn >= turnLimit || actions.indices.none { enabled(s, it) } -> RuleOutcome.LOST
        else -> RuleOutcome.PLAY
    }

    fun play(s: RuleState, action: Int): RuleState {
        if (outcome(s) != RuleOutcome.PLAY || !enabled(s, action)) return s
        val next = actions[action].change.apply(s).copy(turn = s.turn + 1)
        return if (interval > 0 && next.turn % interval == 0) event.apply(next) else next
    }

    // At most 100 states per turn. Evaluate the same moves, world events and terminal
    // ordering the player uses. Reject automatic wins and games without decisions.
    internal fun playable(): Boolean {
        if (outcome(start) != RuleOutcome.PLAY) return false
        val first = actions.indices.filter { enabled(start, it) }.map { play(start, it) }.distinct()
        if (first.size < 2 || first.any { outcome(it) == RuleOutcome.WON }) return false
        var layer = first
        var canWin = false
        var canLose = false
        repeat(turnLimit) {
            val next = mutableSetOf<RuleState>()
            for (state in layer) {
                when (outcome(state)) {
                    RuleOutcome.WON -> canWin = true
                    RuleOutcome.LOST -> canLose = true
                    RuleOutcome.PLAY -> actions.indices.filter { enabled(state, it) }.forEach { next += play(state, it) }
                }
            }
            if (canWin && canLose) return true
            if (next.isEmpty()) return false
            layer = next.toList()
        }
        return false
    }
}

private val comparisonPattern = Regex("""([AB])\s*(>=|<=|==|=)\s*([0-9])""")
private fun condition(text: String): GameCondition? {
    val m = comparisonPattern.matchEntire(text.trim()) ?: return null
    val op = if (m.groupValues[2] == "==") Compare.EXACT else Compare.entries.first { it.sign == m.groupValues[2] }
    return GameCondition(Meter.valueOf(m.groupValues[1]), op, m.groupValues[3].toInt())
}
private fun numbers(text: String, size: Int): List<Int>? {
    val tokens = text.trim().split(Regex("""\s+"""))
    if (tokens.size != size) return null
    return tokens.map { it.toIntOrNull() ?: return null }
}

fun parseInventedGame(raw: String): InventedGame? {
    if (raw.length > 720) return null
    val lines = normalizedDesignLines(raw, "RULES")
    if (lines.size !in 9..11 || lines[0] != "RULES" || !plainField(lines[1], 48)) return null
    val names = lines[2].split('|').map(String::trim)
    if (names.size != 2 || names.any { !plainField(it, 20) } || names[0].equals(names[1], true)) return null
    val (a, b, turns) = numbers(lines[3], 3) ?: return null
    if (a !in 0..9 || b !in 0..9 || turns !in 4..24) return null
    val win = condition(lines[4]) ?: return null
    val loss = condition(lines[5]) ?: return null
    val (every, da, db) = numbers(lines[6], 3) ?: return null
    if (every !in 0..6 || da !in -3..3 || db !in -3..3 || ((every == 0) != (da == 0 && db == 0))) return null
    val actions = lines.drop(7).map { line ->
        val fields = line.split('|').map(String::trim)
        if (fields.size != 3 || !plainField(fields[0], 32)) return null
        val gate = if (fields[1] == "*") null else condition(fields[1]) ?: return null
        val (x, y) = numbers(fields[2], 2) ?: return null
        if (x !in -4..4 || y !in -4..4 || (x == 0 && y == 0)) return null
        InventedAction(fields[0], gate, GameChange(x, y))
    }
    if (actions.distinctBy { it.label.lowercase() }.size != actions.size ||
        actions.distinctBy { it.gate to it.change }.size != actions.size) return null
    return InventedGame(lines[1], names[0], names[1], RuleState(a,b), turns, win, loss, every, GameChange(da,db), actions)
        .takeIf { it.playable() }
}

fun inventedGamePrompt(theme: String, ko: Boolean): String = """
    Invent an original short decision game for this player's request: ${theme.take(240).replace(Regex("""\s+"""), " ")}
    Design the goal, danger, resources, moves, tradeoffs and optional recurring event yourself.
    Write names in ${if (ko) "Korean" else "English"}. Return plain lines in this exact order; substitute values:
    RULES
    game title
    resource A name|resource B name
    startingA startingB turnLimit
    win comparison
    loss comparison
    eventPeriod deltaA deltaB
    action name|requirement|deltaA deltaB
    Add 1 to 3 more action lines (2..4 total). Numbers are integers separated by spaces.
    Resources clamp to 0..9. Comparisons look like A>=7, B<=0 or A=5. Requirements use a comparison or *.
    Use 4..24 turns; reach the goal after at least two moves, before losing. Allow two distinct moves initially.
    Action deltas -4..4. Event after every 1..6 turns, deltas -3..3, or use 0 0 0 for no event.
    A poor strategy must be able to lose. Output no explanations or code fences.
""".trimIndent()
