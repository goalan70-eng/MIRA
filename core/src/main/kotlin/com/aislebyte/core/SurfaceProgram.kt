package com.aislebyte.core

enum class SceneSurface { TITLE, REPLY, AVATAR }

/** One reversible translation on an existing visual layer. Distances are in dp. */
data class SurfaceMove(val surface: SceneSurface, val x: Int, val y: Int, val peak: Int) {
    fun valid() = x in -8..8 && y in -8..8 && (x != 0 || y != 0) && peak in 25..75

    fun weight(progress: Float): Float {
        val t = progress.coerceIn(0f, 1f)
        val pivot = peak / 100f
        val u = if (t < pivot) t / pivot else (1f - t) / (1f - pivot)
        return u * u * (3f - 2f * u)
    }
}

internal object SurfaceProgram {
    private val instruction = Regex("(OPENING|MIDDLE|ACCENT|ENDING):(TITLE|REPLY|AVATAR):(-?[0-8]):(-?[0-8]):([0-9]{2})")

    fun parse(code: String, slots: List<String>): Map<String, List<SurfaceMove>>? {
        if (code.length !in 1..200) return null
        val program = mutableMapOf<String, MutableList<SurfaceMove>>()
        val commands = code.split(';').map(String::trim).filter(String::isNotEmpty)
        if (commands.isEmpty()) return null
        for (command in commands) {
            val parts = instruction.matchEntire(command)?.groupValues ?: return null
            val slot = parts[1].lowercase()
            if (slot !in slots) return null
            val move = SurfaceMove(SceneSurface.valueOf(parts[2]), parts[3].toInt(), parts[4].toInt(), parts[5].toInt())
            val track = program.getOrPut(slot) { mutableListOf() }
            if (!move.valid() || track.size >= 2 || track.any { it.surface == move.surface }) return null
            track += move
        }
        return program
    }
}
