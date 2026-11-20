package com.aislebyte.core

private inline fun <reified T: Enum<T>> fieldEnum(text: String) = enumValues<T>().firstOrNull { it.name == text }

// Explicit action requests should never silently become turn-based games.
internal fun requiresPush(theme: String): Boolean =
    listOf("밀어내", "밀쳐", "push back", "repel", "knockback").any { theme.contains(it,ignoreCase = true) }

internal fun actionMotionHint(theme: String): FieldMotion? {
    val text = theme.lowercase()
    if (listOf("턴제", "turn-based", "turn based").any(text::contains)) return null
    return when {
        listOf("플랫포머", "platformer", "발판", "점프", "jump", "점프 러너").any(text::contains) -> FieldMotion.RUN
        listOf("뱀서", "뱀파이어 서바이버", "vampire survivor", "survivor-like", "자동 사격", "auto-fire",
            "피하는", "dodge", "실시간", "top-down", "auto fire").any(text::contains) || requiresPush(text) -> FieldMotion.ROAM
        else -> null
    }
}

fun fieldDesignPrompt(theme: String, ko: Boolean, motion: FieldMotion?): String = """
    Invent a playable real-time game based on the request: ${theme.take(240).replace(Regex("""\s+"""), " ")}
    Choose the map, collectible, hazard behavior, pulse rule and objective. Use ${if (ko) "Korean" else "English"} for names.
    Output these plain lines, followed by your own rectangular ASCII board. No fences:
    FIELD
    Short title
    collectible name|enemy name
    motion goal target ticks
    trigger effect period patrol
    then 3..7 board rows of equal width 6..12 using only . # S E * X
    S = one start, E = exit, # = solid, * = item (max 4), X = enemy (max 3).
    Motion ${motion?.name ?: "RUN or ROAM"}. RUN auto-moves right, can jump two tiles: provide ground under S and a short gap that needs a jump.
    ROAM moves in four directions. Enemies patrol open horizontal/vertical lines, one cell per two ticks.
    Goal EXIT (target 0..4 items needed at exit), GATHER (target 1..4 items), CLEAR (1..3 enemies, needs REMOVE),
    or SURVIVE (target 0, moving enemy must threaten an idle player). Give 12..96 ticks.
    Trigger AUTO, IDLE or MOVE. After period 1..5 consecutive matching ticks apply PUSH or REMOVE to adjacent enemies.
    ${if (requiresPush(theme)) "This request requires PUSH and at least one enemy X." else ""}
    Patrol STILL, HORIZONTAL or VERTICAL. Separate tokens with spaces. Ensure the objective is reachable.
""".trimIndent()

fun parseInventedField(raw: String, motionHint: FieldMotion? = null, pushRequired: Boolean = false): InventedField? {
    if (raw.length > 540) return null
    val lines = raw.trim().lines().map { it.trim() }
    if (lines.size !in 8..12 || lines[0] != "FIELD" || !plainField(lines[1],48)) return null
    val names = lines[2].split('|').map(String::trim)
    if (names.size != 2 || names.any { !plainField(it,20) } || names[0].equals(names[1], true)) return null
    val config = lines[3].split(Regex("""\s+"""))
    val action = lines[4].split(Regex("""\s+"""))
    if (config.size != 4 || action.size != 4) return null
    val motion = fieldEnum<FieldMotion>(config[0]) ?: return null
    if (motionHint != null && motion != motionHint) return null
    val goal = fieldEnum<FieldGoal>(config[1]) ?: return null
    val target = config[2].toIntOrNull() ?: return null
    val ticks = config[3].toIntOrNull()?.takeIf { it in 12..96 } ?: return null
    val trigger = fieldEnum<FieldTrigger>(action[0]) ?: return null
    val effect = fieldEnum<FieldEffect>(action[1]) ?: return null
    val period = action[2].toIntOrNull()?.takeIf { it in 1..5 } ?: return null
    val patrol = fieldEnum<FieldPatrol>(action[3]) ?: return null
    val rows = lines.drop(5)
    val width = rows.first().length
    if (width !in 6..12 || rows.any { it.length != width || it.any { tile -> tile !in ".#SE*X" } }) return null
    val tiles = rows.joinToString("")
    val items = tiles.count { it == '*' }
    val enemies = tiles.count { it == 'X' }
    if (tiles.count { it == 'S' } != 1 || tiles.count { it == 'E' } > 1 || items > 4 || enemies > 3) return null
    if (pushRequired && (effect != FieldEffect.PUSH || enemies == 0)) return null
    val consistent = when (goal) {
        FieldGoal.EXIT -> 'E' in tiles && target in 0..items
        FieldGoal.GATHER -> target in 1..items
        FieldGoal.CLEAR -> effect == FieldEffect.REMOVE && target in 1..enemies
        FieldGoal.SURVIVE -> target == 0 && enemies > 0 && patrol != FieldPatrol.STILL
    }
    if (!consistent) return null
    if (motion == FieldMotion.RUN && tiles.getOrNull(tiles.indexOf('S') + width) != '#') return null
    return InventedField(lines[1], names[0], names[1], rows, motion, goal, target, ticks, trigger, effect, period, patrol)
        .takeIf { it.playable() }
}
