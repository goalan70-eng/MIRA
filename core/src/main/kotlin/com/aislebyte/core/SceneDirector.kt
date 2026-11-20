package com.aislebyte.core

enum class SceneStyle { FRACTURE, ECHO, SIGNAL_LOSS }
enum class SceneEffect { PAUSE, TEXT_GLITCH, TEXT_DISTORT, ATMOSPHERE, AVATAR_FREEZE, AVATAR_CLOSE_UP }
data class SceneStep(val effect: SceneEffect, val durationMs: Long)
data class ScenePlan(val style: SceneStyle, val steps: List<SceneStep>)
data class DirectorPreferences(val enabled: Boolean = false, val unicode: Boolean = true, val atmosphere: Boolean = false,
    val closeUp: Boolean = false, val reducedMotion: Boolean = true, val style: SceneStyle? = null)
data class DirectorHistory(val style: SceneStyle? = null, val effects: Set<SceneEffect> = emptySet(), val interrupted: Boolean = false)
data class DirectorContext(val trigger: EventTrigger, val effects: Set<SceneEffect>, val styles: Set<SceneStyle>, val intensityLimit: Int,
    val recentStyle: SceneStyle? = null, val recentEffects: Set<SceneEffect> = emptySet(), val interrupted: Boolean = false) {
    fun toWire(): String {
        fun <T : Enum<T>> names(values: Set<T>) = values.sortedBy { it.ordinal }.joinToString(",", "[", "]") { "\"${it.name}\"" }
        return "{\"trigger\":\"${trigger.name}\",\"allowedEffects\":${names(effects)},\"allowedStyles\":${names(styles)},\"intensityLimit\":$intensityLimit," +
            "\"recentStyle\":${recentStyle?.let { "\"${it.name}\"" } ?: "null"},\"recentEffects\":${names(recentEffects)},\"interrupted\":$interrupted}"
    }
}
object SceneRules {
    const val RECOVERY_MS = 300L
    fun context(preferences: DirectorPreferences, intensity: Int, trigger: EventTrigger, history: DirectorHistory = DirectorHistory()): DirectorContext? {
        if (!preferences.enabled || preferences.reducedMotion || intensity !in 1..2) return null
        val limit = if (history.interrupted) 1 else intensity
        val effects = buildSet {
            add(SceneEffect.PAUSE); add(SceneEffect.AVATAR_FREEZE)
            if (preferences.unicode) { add(SceneEffect.TEXT_GLITCH); add(SceneEffect.TEXT_DISTORT) }
            if (preferences.atmosphere && limit == 2) add(SceneEffect.ATMOSPHERE)
            if (preferences.closeUp && limit == 2) add(SceneEffect.AVATAR_CLOSE_UP)
        }
        return DirectorContext(trigger, effects, preferences.style?.let { setOf(it) } ?: SceneStyle.entries.toSet(), limit,
            history.style, history.effects, history.interrupted)
    }
    fun valid(plan: ScenePlan, durationMs: Long, intensity: Int, context: DirectorContext? = null): Boolean {
        if (intensity !in 1..2 || durationMs !in 1500..3000 || plan.steps.size !in 2..4 ||
            plan.steps.map { it.effect }.distinct().size != plan.steps.size) return false
        if (context != null && (intensity > context.intensityLimit || plan.style !in context.styles || plan.steps.any { it.effect !in context.effects })) return false
        for (step in plan.steps) {
            val max = when (step.effect) {
                SceneEffect.AVATAR_CLOSE_UP -> 220L
                SceneEffect.PAUSE, SceneEffect.TEXT_GLITCH, SceneEffect.AVATAR_FREEZE -> 600L
                else -> 900L
            }
            if (step.durationMs !in 100..max || (intensity < 2 && step.effect in setOf(SceneEffect.ATMOSPHERE, SceneEffect.AVATAR_CLOSE_UP))) return false
        }
        return plan.steps.sumOf { it.durationMs } + RECOVERY_MS == durationMs
    }
}
data class SceneMoment(val effect: SceneEffect? = null, val phase: EffectPhase = EffectPhase.NORMAL)
object SceneTimeline {
    fun at(plan: ScenePlan, durationMs: Long, elapsed: Long): SceneMoment {
        if (elapsed < 0 || elapsed >= durationMs || !SceneRules.valid(plan, durationMs, 2)) return SceneMoment()
        var boundary = 0L
        for (step in plan.steps) {
            boundary += step.durationMs
            if (elapsed < boundary) return SceneMoment(step.effect, when (step.effect) {
                SceneEffect.PAUSE -> EffectPhase.NORMAL
                SceneEffect.TEXT_GLITCH -> EffectPhase.GLITCH
                SceneEffect.TEXT_DISTORT, SceneEffect.AVATAR_CLOSE_UP -> EffectPhase.DISTORT
                SceneEffect.ATMOSPHERE -> EffectPhase.EXPRESSION
                SceneEffect.AVATAR_FREEZE -> EffectPhase.FREEZE
            })
        }
        return SceneMoment(phase = EffectPhase.RECOVER)
    }
}

/** Fixed-slot wire contract. NONE/0 is allowed only in unused trailing slots. */
object SceneWire {
    val keys = setOf("type", "durationMs", "intensity", "style") + (1..4).flatMap { listOf("step$it", "step${it}Ms") }
    fun parse(fields: Map<String, String>): ScenePlan? {
        if (fields.keys != keys) return null
        val style = SceneStyle.entries.find { "\"${it.name}\"" == fields["style"] } ?: return null
        val steps = mutableListOf<SceneStep>(); var ended = false
        for (n in 1..4) {
            val duration = fields["step${n}Ms"]?.toLongOrNull() ?: return null
            if (fields["step$n"] == "\"NONE\"") { if (duration != 0L) return null; ended = true; continue }
            if (ended) return null
            val effect = SceneEffect.entries.find { "\"${it.name}\"" == fields["step$n"] } ?: return null
            steps += SceneStep(effect, duration)
        }
        return ScenePlan(style, steps)
    }
}

/** Authored rules for private usage scenes and scripted demos. Cloud chat scenes have no fallback. */
object ScriptedScenePlanner {
    fun propose(context: AbstractStoryContext): StoryProposal? {
        val c = context.director ?: return null
        val choices = c.styles.sortedBy { it.ordinal }.let { all -> all.filter { it != c.recentStyle }.ifEmpty { all } }
        val style = choices.getOrNull(((context.sequence - 1) % choices.size.coerceAtLeast(1)).toInt()) ?: return null
        val orders = listOf(
            listOf(SceneEffect.TEXT_DISTORT, SceneEffect.ATMOSPHERE, SceneEffect.AVATAR_FREEZE, SceneEffect.AVATAR_CLOSE_UP),
            listOf(SceneEffect.AVATAR_FREEZE, SceneEffect.TEXT_GLITCH, SceneEffect.TEXT_DISTORT, SceneEffect.AVATAR_CLOSE_UP),
            listOf(SceneEffect.TEXT_GLITCH, SceneEffect.ATMOSPHERE, SceneEffect.TEXT_DISTORT, SceneEffect.AVATAR_CLOSE_UP))
        var steps = orders[((context.sequence - 1) % orders.size).toInt()].filter { it in c.effects }.map {
            SceneStep(it, when (it) { SceneEffect.TEXT_DISTORT -> 700; SceneEffect.ATMOSPHERE -> 600; SceneEffect.AVATAR_CLOSE_UP -> 200; else -> 400 })
        }
        if (steps.size < 2 || steps.sumOf { it.durationMs } < 1200) steps = listOf(SceneStep(SceneEffect.AVATAR_FREEZE,600),SceneStep(SceneEffect.PAUSE,600))
        val plan = ScenePlan(style, steps)
        val total = steps.sumOf { it.durationMs } + SceneRules.RECOVERY_MS
        return if (SceneRules.valid(plan,total,c.intensityLimit,c)) StoryProposal(EventType.DIRECTED_SCENE,total,c.intensityLimit,plan) else null
    }
}
