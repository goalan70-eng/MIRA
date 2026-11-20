package com.aislebyte.core

import kotlin.math.abs

enum class FieldMotion { RUN, ROAM }
enum class FieldGoal { EXIT, GATHER, SURVIVE, CLEAR }
enum class FieldTrigger { IDLE, MOVE, AUTO }
enum class FieldEffect { PUSH, REMOVE }
enum class FieldPatrol { STILL, HORIZONTAL, VERTICAL }
enum class FieldInput { WAIT, LEFT, RIGHT, UP, DOWN, JUMP }
data class FieldState(
    val cell: Int, val tick: Int = 0, val lift: Int = 0, val items: Int = 0,
    val cleared: Int = 0, val charge: Int = 0, val pulse: Boolean = false,
    val outcome: RuleOutcome = RuleOutcome.PLAY,
)

class InventedField internal constructor(
    val title: String, val itemName: String, val foeName: String, val rows: List<String>,
    val motion: FieldMotion, val goal: FieldGoal, val target: Int, val limit: Int,
    val trigger: FieldTrigger, val effect: FieldEffect, val period: Int, val patrol: FieldPatrol,
) {
    val width = rows.first().length
    val height = rows.size
    private val tiles = rows.joinToString("")
    val start = FieldState(tiles.indexOf('S'))
    val pickups = tiles.indices.filter { tiles[it] == '*' }
    private val spawns = tiles.indices.filter { tiles[it] == 'X' }
    val enemyCount get() = spawns.size
    private val inputs = if (motion == FieldMotion.RUN) listOf(FieldInput.WAIT, FieldInput.JUMP)
        else listOf(FieldInput.WAIT, FieldInput.LEFT, FieldInput.RIGHT, FieldInput.UP, FieldInput.DOWN)

    private fun neighbor(cell: Int, dx: Int, dy: Int): Int {
        val x = cell % width + dx
        val y = cell / width + dy
        if (x !in 0 until width || y !in 0 until height) return -1
        val dest = y * width + x
        return if (tiles[dest] == '#') -1 else dest
    }

    // Patrols move one open tile every two ticks, reversing at walls or edges.
    private val paths = spawns.map { spawn ->
        val dx = if (patrol == FieldPatrol.HORIZONTAL) 1 else 0
        val dy = if (patrol == FieldPatrol.VERTICAL) 1 else 0
        if (dx + dy == 0) listOf(spawn) else {
            val back = generateSequence(spawn) { neighbor(it, -dx, -dy).takeIf { n -> n >= 0 } }.toList().reversed()
            val ahead = generateSequence(spawn) { neighbor(it, dx, dy).takeIf { n -> n >= 0 } }.drop(1).toList()
            val line = back + ahead
            val cycle = line + line.drop(1).dropLast(1).reversed()
            List(cycle.size) { cycle[(it + back.lastIndex) % cycle.size] }
        }
    }
    private fun near(a: Int, b: Int) = abs(a % width - b % width) + abs(a / width - b / width) <= 1

    fun enemyCell(index: Int, state: FieldState): Int {
        if (state.cleared and (1 shl index) != 0) return -1
        val path = paths[index]
        val cell = path[(state.tick / 2) % path.size]
        if (!state.pulse || effect != FieldEffect.PUSH || !near(cell, state.cell)) return cell
        val dx = (cell % width).compareTo(state.cell % width)
        val dy = (cell / width).compareTo(state.cell / width)
        if (dx == 0 && dy == 0) {
            for ((x,y) in listOf(1 to 0, -1 to 0, 0 to -1, 0 to 1)) {
                val free = neighbor(cell,x,y)
                if (free >= 0) return free
            }
            return cell
        }
        return neighbor(cell,dx,dy).takeIf { it >= 0 } ?: cell
    }

    fun step(state: FieldState, input: FieldInput): FieldState {
        if (state.outcome != RuleOutcome.PLAY || input !in inputs) return state
        var cell = state.cell
        var lift = state.lift
        val tick = state.tick + 1
        if (motion == FieldMotion.RUN) {
            // An empty bottom edge is a fall, not a floor.
            val grounded = cell / width < height - 1 && tiles[cell + width] == '#'
            if (input == FieldInput.JUMP && grounded) lift = 2
            if (lift > 0) {
                val above = neighbor(cell, 0, -1)
                if (above >= 0) { cell = above; lift-- } else lift = 0
            } else if (!grounded) {
                if (cell / width == height - 1) return state.copy(tick = tick, outcome = RuleOutcome.LOST)
                cell = neighbor(cell, 0, 1)
            }
            cell = neighbor(cell, 1, 0).takeIf { it >= 0 } ?: cell
        } else {
            val destination = when (input) {
                FieldInput.LEFT -> neighbor(cell,-1,0)
                FieldInput.RIGHT -> neighbor(cell,1,0)
                FieldInput.UP -> neighbor(cell,0,-1)
                FieldInput.DOWN -> neighbor(cell,0,1)
                else -> cell
            }
            if (destination >= 0) cell = destination
        }
        val moved = state.cell != cell
        val charging = when (trigger) {
            FieldTrigger.IDLE -> !moved
            FieldTrigger.MOVE -> moved
            FieldTrigger.AUTO -> true
        }
        val charge = if (charging) state.charge + 1 else 0
        val pulse = charge >= period
        val pickup = pickups.indexOf(cell)
        val items = if (pickup >= 0) state.items or (1 shl pickup) else state.items
        val next = FieldState(cell, tick, lift, items, state.cleared, if (pulse) 0 else charge, pulse)
        var cleared = state.cleared
        var collision = false
        for (i in paths.indices) {
            val enemy = enemyCell(i,next)
            if (enemy < 0) continue
            if (pulse && effect == FieldEffect.REMOVE && near(cell,enemy)) cleared = cleared or (1 shl i)
            else if (enemy == cell) collision = true
        }
        val gathered = Integer.bitCount(items) >= target
        val success = when (goal) {
            FieldGoal.EXIT -> tiles[cell] == 'E' && gathered
            FieldGoal.GATHER -> gathered
            FieldGoal.CLEAR -> Integer.bitCount(cleared) >= target
            FieldGoal.SURVIVE -> tick >= limit
        }
        val outcome = when {
            collision -> RuleOutcome.LOST
            success -> RuleOutcome.WON
            tick >= limit -> RuleOutcome.LOST
            else -> RuleOutcome.PLAY
        }
        return next.copy(cleared = cleared, outcome = outcome)
    }

    // Validation runs the actual simulator. Budget exhaustion rejects the proposal.
    internal fun playable(): Boolean {
        if (inputs.any { step(start,it).outcome == RuleOutcome.WON }) return false
        if (motion == FieldMotion.ROAM && inputs.drop(1).none { step(start,it).cell != start.cell }) return false
        var idle = start
        repeat(limit) { idle = step(idle, FieldInput.WAIT) }
        if (idle.outcome == RuleOutcome.WON && (motion == FieldMotion.RUN || goal == FieldGoal.SURVIVE)) return false
        if (goal == FieldGoal.SURVIVE) {
            for (move in inputs.drop(1)) {
                var s = start
                repeat(limit) { s = step(s, move) }
                if (s.outcome == RuleOutcome.WON) return true
            }
        }
        var layer = setOf(start)
        var transitions = 0
        repeat(limit) {
            val next = HashSet<FieldState>()
            for (s in layer) for (move in inputs) {
                if (++transitions > 100_000) return false
                val n = step(s,move)
                if (n.outcome == RuleOutcome.WON && n.tick >= 2) return true
                if (n.outcome == RuleOutcome.PLAY) next += n
            }
            if (next.isEmpty()) return false
            layer = next
        }
        return false
    }
}
