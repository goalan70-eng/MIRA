package com.aislebyte.core

enum class SceneStyle { FRACTURE, ECHO, SIGNAL_LOSS }
enum class IllusionChannel { TEXT, SCREEN, SOUND }
enum class SceneEffect(val illusion: IllusionChannel? = null, val enabled: Boolean = true) { PAUSE, TEXT_GLITCH, TEXT_DISTORT, ATMOSPHERE, AVATAR_FREEZE, AVATAR_CLOSE_UP,
    REPLY_VOID, STRAY_TYPING, PORTRAIT_ABSENCE, EDGE_SHADOW,
    DOT_ARRIVAL, PORTRAIT_LAG, IME_UNSETTLED,
    HEADER_SHIFT, TITLE_ROLL, DIVIDER_SLIP, COMPOSER_ECHO,
    DRAFT_TAKEOVER(IllusionChannel.TEXT), HISTORY_REWRITE(IllusionChannel.TEXT),
    TYPING_STALL(IllusionChannel.TEXT), RETRACTED_REPLY(IllusionChannel.TEXT), TEXT_DECAY(IllusionChannel.TEXT),
    FALSE_DISMISS(IllusionChannel.SCREEN), CLOCK_BLEED(IllusionChannel.SCREEN),
    RETURN_ECHO(IllusionChannel.SCREEN), STATUS_ECHO(IllusionChannel.SCREEN), MICRO_SHADOW(IllusionChannel.SCREEN),
    ACROSTIC_REPLY(IllusionChannel.TEXT, enabled = false), STYLE_ECHO(IllusionChannel.TEXT),
    PORTRAIT_CREEP(IllusionChannel.SCREEN), BUBBLE_DRIFT(IllusionChannel.SCREEN),
    TYPE_LURCH(IllusionChannel.SCREEN), TERMINAL_RESET(IllusionChannel.SCREEN),
    STATIC_CUT(IllusionChannel.SOUND), SCRATCH_KEYS(IllusionChannel.SOUND);

    companion object {
        val enabledEffects = entries.filter { it.enabled }
    }

    val capability get() = when (this) {
        DOT_ARRIVAL -> STRAY_TYPING
        PORTRAIT_LAG -> PORTRAIT_ABSENCE
        IME_UNSETTLED -> REPLY_VOID
        else -> this
    }

    val chatAnomaly get() = illusion != null || when (capability) {
        REPLY_VOID, STRAY_TYPING, PORTRAIT_ABSENCE, EDGE_SHADOW, HEADER_SHIFT, TITLE_ROLL, DIVIDER_SLIP, COMPOSER_ECHO -> true
        else -> false
    }
}
enum class SceneFace { ORIGINAL, SMILE, STARE }
enum class SceneDelivery { DEADPAN, HESITANT, BRIGHT }
data class SceneStep(val effect: SceneEffect, val durationMs: Long, val face: SceneFace? = null, val backdrop: Boolean = false, val moves: List<SurfaceMove> = emptyList(), val layers: List<LayerCue> = emptyList(), val sound: SceneEffect? = null)
enum class SceneGlyph(val text: String) { CURSOR("▏"), DOT("·"), BLOCK("▎"), RING("◌") }
enum class GlyphAnchor { REPLY, BUBBLE, AVATAR }
data class GlyphPoint(val beat: Int, val anchor: GlyphAnchor)
data class GlyphPath(val glyph: SceneGlyph, val origin: GlyphPoint, val arrival: GlyphPoint, val dim: Boolean = false) {
    fun anchorAt(beat: Int): GlyphAnchor? = when {
        beat < origin.beat -> null
        beat < arrival.beat -> origin.anchor
        else -> arrival.anchor
    }
}
data class ScenePlan(val style: SceneStyle, val steps: List<SceneStep>, val delivery: SceneDelivery? = null, val motif: String? = null, val glyphPath: GlyphPath? = null, val outlets: Set<SceneOutlet>? = null, val route: SceneRoute? = null)
data class DirectorPreferences(val enabled: Boolean = false, val unicode: Boolean = true, val atmosphere: Boolean = false,
    val closeUp: Boolean = false, val reducedMotion: Boolean = true, val style: SceneStyle? = null, val sound: Boolean = false, val outlets: Set<SceneOutlet> = emptySet())
/** Session-only scene geometry. Never serialized in the cloud context. */
data class DrawnStroke(val beat: SceneEffect, val layer: Int)
data class RecentScene(val plan: ScenePlan, val interrupted: Boolean, val drawn: Set<DrawnStroke> = emptySet())

private fun ScenePlan.visualSignature(): ScenePlan {
    val authored = route != null || glyphPath != null || steps.any { it.layers.isNotEmpty() || it.moves.isNotEmpty() }
    return copy(style = SceneStyle.ECHO, delivery = null, outlets = outlets.orEmpty(), steps = steps.map { step ->
        // Pauses and held portraits often provide the timing underneath a drawn layer.
        val carrier = authored && step.effect in setOf(SceneEffect.PAUSE, SceneEffect.AVATAR_FREEZE)
        step.copy(effect = if (carrier) SceneEffect.PAUSE else step.effect, durationMs = 0, face = null,
            layers = step.layers.map { cue -> cue.copy(
                pose = cue.pose?.copy(opacity = 0),
                trace = cue.trace?.let { stroke ->
                    val origin = stroke.origin?.let { source ->
                        if (source.beat == SceneEffect.AVATAR_FREEZE) source.copy(beat = SceneEffect.PAUSE) else source
                    }
                    stroke.copy(ink = TraceInk.ASH, origin = origin)
                }) })
    })
}

data class DirectorHistory(val style: SceneStyle? = null, val effects: Set<SceneEffect> = emptySet(), val interrupted: Boolean = false,
    val recentOrders: List<List<SceneEffect>> = emptyList(), val scenes: List<RecentScene> = emptyList()) {
    fun after(scene: ScenePlan, interrupted: Boolean, drawn: Set<DrawnStroke> = emptySet()): DirectorHistory {
        val order = scene.steps.map { it.effect }
        val used = if (scene.steps.any { it.backdrop }) order.toSet() + SceneEffect.ATMOSPHERE else order.toSet()
        return DirectorHistory(scene.style, used, interrupted, (recentOrders + listOf(order)).takeLast(3),
            (scenes + RecentScene(scene, interrupted, if (interrupted) emptySet() else drawn.toSet())).takeLast(3))
    }
}
data class DirectorContext(val trigger: EventTrigger, val effects: Set<SceneEffect>, val styles: Set<SceneStyle>, val intensityLimit: Int,
    val recentStyle: SceneStyle? = null, val recentEffects: Set<SceneEffect> = emptySet(), val interrupted: Boolean = false,
    val recentOrders: List<List<SceneEffect>> = emptyList(), val outlets: Set<SceneOutlet> = emptySet(),
    val scenes: List<RecentScene> = emptyList()) {
    fun repeats(plan: ScenePlan): Boolean {
        val signature = plan.visualSignature()
        val legacyOrders = recentOrders.dropLast(minOf(scenes.size, recentOrders.size))
        return plan.steps.map { it.effect } in legacyOrders || scenes.any { it.plan.visualSignature() == signature }
    }

    fun reusableTrace(): LayerCue? {
        if (trigger != EventTrigger.CHAT || intensityLimit != 2 || SceneEffect.ATMOSPHERE !in effects) return null
        for (recent in scenes.asReversed()) {
            if (recent.interrupted) break
            for (beat in recent.plan.steps.asReversed()) {
                for (index in beat.layers.indices.reversed()) {
                    val cue = beat.layers[index]
                    if (cue.op == LayerOp.TRACE && DrawnStroke(beat.effect, index) in recent.drawn && cue.allowed(effects)) return cue
                }
            }
        }
        return null
    }

    fun toWire(): String {
        fun <T : Enum<T>> names(values: Set<T>) = values.sortedBy { it.ordinal }.joinToString(",", "[", "]") { "\"${it.name}\"" }
        val orders = recentOrders.joinToString(",", "[", "]") { order ->
            order.joinToString(",", "[", "]") { "\"${it.name}\"" }
        }
        val hosts = if (outlets.isEmpty()) "" else "\"allowedHosts\":${names(outlets)},"
        val trace = reusableTrace()?.let { "\"traceFrom\":\"${it.from.name}\"," }.orEmpty()
        return "{${trace}${hosts}\"trigger\":\"${trigger.name}\",\"allowedEffects\":${names(effects)},\"allowedStyles\":${names(styles)},\"intensityLimit\":$intensityLimit," +
            "\"recentStyle\":${recentStyle?.let { "\"${it.name}\"" } ?: "null"},\"recentEffects\":${names(recentEffects)},\"interrupted\":$interrupted,\"recentOrders\":$orders}"
    }
}
object SceneRules {
    const val RECOVERY_MS = 300L
    const val MOTIF_SIDE = 5
    private val motifPattern = Regex("[XO]{25}")
    fun context(preferences: DirectorPreferences, intensity: Int, trigger: EventTrigger, history: DirectorHistory = DirectorHistory()): DirectorContext? {
        if (!preferences.enabled || preferences.reducedMotion || intensity !in 1..2) return null
        val limit = if (history.interrupted) 1 else intensity
        val effects = buildSet {
            add(SceneEffect.PAUSE); add(SceneEffect.AVATAR_FREEZE)
            if (preferences.unicode) { add(SceneEffect.TEXT_GLITCH); add(SceneEffect.TEXT_DISTORT) }
            if (preferences.atmosphere && limit == 2) add(SceneEffect.ATMOSPHERE)
            if (preferences.closeUp && limit == 2) add(SceneEffect.AVATAR_CLOSE_UP)
            if (trigger == EventTrigger.CHAT && limit == 2) {
                addAll(SceneEffect.enabledEffects.filter { when (it.illusion) {
                    IllusionChannel.TEXT -> preferences.unicode
                    IllusionChannel.SCREEN -> preferences.atmosphere
                    IllusionChannel.SOUND -> preferences.sound
                    null -> false
                } })
                if (preferences.unicode) { add(SceneEffect.REPLY_VOID); add(SceneEffect.STRAY_TYPING) }
                if (preferences.closeUp) add(SceneEffect.PORTRAIT_ABSENCE)
                if (preferences.atmosphere) {
                    add(SceneEffect.EDGE_SHADOW)
                    add(SceneEffect.HEADER_SHIFT)
                    add(SceneEffect.TITLE_ROLL)
                    add(SceneEffect.DIVIDER_SLIP)
                    add(SceneEffect.COMPOSER_ECHO)
                }
            }
        }
        return DirectorContext(trigger, effects, preferences.style?.let { setOf(it) } ?: SceneStyle.entries.toSet(), limit,
            history.style, history.effects, history.interrupted, history.recentOrders.takeLast(minOf(3, effects.size - 1)),
            preferences.outlets.takeIf { trigger == EventTrigger.CHAT && limit == 2 }.orEmpty(),
            history.scenes.takeLast(minOf(3, effects.size - 1)))
    }
    // Short composed scenes spend the remaining time in normal presentation.
    fun maxStepDuration(effect: SceneEffect) = when (effect) {
        SceneEffect.ACROSTIC_REPLY -> 1800L
        SceneEffect.AVATAR_CLOSE_UP -> 220L
        SceneEffect.PAUSE, SceneEffect.TEXT_GLITCH, SceneEffect.AVATAR_FREEZE -> 600L
        else -> 900L
    }

    fun playbackDuration(plan: ScenePlan): Long {
        val total = plan.steps.sumOf { it.durationMs } + RECOVERY_MS
        return if (plan.delivery == null) total else maxOf(1500L, total)
    }
    fun valid(plan: ScenePlan, durationMs: Long, intensity: Int, context: DirectorContext? = null): Boolean {
        if (intensity !in 1..2 || durationMs !in 1500..3000 || plan.steps.size !in 2..4 ||
            plan.steps.map { it.effect }.distinct().size != plan.steps.size) return false
        if (context != null && (intensity > context.intensityLimit || plan.style !in context.styles || plan.steps.any { it.effect.capability !in context.effects })) return false
        if (!plan.outlets.isNullOrEmpty() && (plan.delivery == null || intensity != 2 ||
                context != null && (context.trigger != EventTrigger.CHAT || !context.outlets.containsAll(plan.outlets)))) return false
        plan.route?.let { route ->
            if (intensity != 2 || plan.delivery == null || plan.glyphPath != null || !route.valid(plan.steps)) return false
            if (context != null && (context.trigger != EventTrigger.CHAT || SceneEffect.ATMOSPHERE !in context.effects ||
                    SceneEffect.TEXT_GLITCH !in context.effects || (LayerTarget.AVATAR in route.stops &&
                        SceneEffect.AVATAR_CLOSE_UP !in context.effects))) return false
        }
        plan.glyphPath?.let { path ->
            if (plan.delivery == null || intensity != 2 || path.origin.beat !in plan.steps.indices ||
                path.arrival.beat !in plan.steps.indices || path.origin.beat >= path.arrival.beat ||
                path.origin.anchor == path.arrival.anchor) return false
            if (context != null && (context.trigger != EventTrigger.CHAT || SceneEffect.TEXT_GLITCH !in context.effects)) return false
            val arrival = plan.steps[path.arrival.beat]
            if (path.dim && (arrival.durationMs < 240 || !(arrival.backdrop || arrival.effect == SceneEffect.ATMOSPHERE))) return false
        }
        if (!GlitchReview.validPairs(plan.steps)) return false
        if (plan.steps.sumOf { it.layers.size } > 6) return false
        val soundCues = plan.steps.mapNotNull { it.sound ?: it.effect.takeIf { effect -> effect.illusion == IllusionChannel.SOUND } }
        if (soundCues.distinct().size != soundCues.size) return false
        var backdropMs = 0L
        for ((index, step) in plan.steps.withIndex()) {
            // A local cut or review must retain the establishing stroke before its transformation.
            for (cue in step.layers) {
                val trace = cue.trace ?: continue
                val origin = trace.origin ?: continue
                val source = plan.steps.take(index).find { it.effect == origin.beat }
                    ?.layers?.singleOrNull { it.trace != null } ?: return false
                if (source.trace?.points != origin.points || source.trace.ink != trace.ink || source.condition != cue.condition) return false
            }
            step.sound?.let {
                if (plan.delivery == null || intensity != 2 || it.illusion != IllusionChannel.SOUND ||
                    step.effect.illusion == IllusionChannel.SOUND ||
                    context != null && (context.trigger != EventTrigger.CHAT || it !in context.effects)) return false
            }
            if (step.layers.isNotEmpty()) {
                if (intensity != 2 || plan.delivery == null || step.layers.size > 2 ||
                    step.layers.any { !it.valid(step.durationMs) } || step.layers.distinct().size != step.layers.size) return false
                if (context != null && (context.trigger != EventTrigger.CHAT ||
                        step.layers.any { !it.allowed(context.effects) })) return false
            }
            if (step.moves.isNotEmpty()) {
                if (intensity != 2 || plan.delivery == null || step.durationMs < 300 || step.moves.size > 2 ||
                    step.moves.any { !it.valid() } || step.moves.distinctBy { it.surface }.size != step.moves.size) return false
                if (context != null && (context.trigger != EventTrigger.CHAT || SceneEffect.ATMOSPHERE !in context.effects ||
                        (step.moves.any { it.surface == SceneSurface.AVATAR } && SceneEffect.AVATAR_CLOSE_UP !in context.effects))) return false
            }
            if (!step.effect.enabled) return false
            if (step.effect.chatAnomaly && (plan.delivery == null || intensity < 2 || (context != null && context.trigger != EventTrigger.CHAT))) return false
            if ((step.face == null) != (plan.delivery == null)) return false
            if (step.backdrop && (step.face == null || step.effect == SceneEffect.ATMOSPHERE ||
                    intensity < 2 || (context != null && SceneEffect.ATMOSPHERE !in context.effects))) return false
            if (step.durationMs !in 100..maxStepDuration(step.effect) || (intensity < 2 && step.effect in setOf(SceneEffect.ATMOSPHERE, SceneEffect.AVATAR_CLOSE_UP))) return false
            if (step.backdrop || step.effect == SceneEffect.ATMOSPHERE) backdropMs += step.durationMs
        }
        if (backdropMs > 900L) return false
        if (plan.motif != null && (plan.delivery == null || backdropMs == 0L ||
                !motifPattern.matches(plan.motif) || 'X' !in plan.motif)) return false
        return playbackDuration(plan) == durationMs
    }
}
data class SceneMoment(val effect: SceneEffect? = null, val phase: EffectPhase = EffectPhase.NORMAL, val faceOnly: Boolean = false, val progress: Float = 0f)
class SceneTimeline private constructor(private val plan: ScenePlan, private val durationMs: Long, private val intensity: Int) {
    // Resolve all beat boundaries once, before any part of the scene becomes visible.
    private val boundaries = plan.steps.runningFold(0L) { offset, step -> offset + step.durationMs }

    companion object {
        fun prepare(plan: ScenePlan, durationMs: Long, intensity: Int = 1): SceneTimeline? =
            if (SceneRules.valid(plan, durationMs, 2)) SceneTimeline(plan, durationMs, intensity) else null

        fun at(plan: ScenePlan, durationMs: Long, elapsed: Long, intensity: Int = 1): SceneMoment =
            prepare(plan, durationMs, intensity)?.at(elapsed) ?: SceneMoment()
    }

    fun at(elapsed: Long): SceneMoment {
        if (elapsed < 0 || elapsed >= durationMs) return SceneMoment()
        val staged = intensity == 2 && plan.delivery != null
        for ((index, step) in plan.steps.withIndex()) {
            val start = boundaries[index]
            val boundary = boundaries[index + 1]
            if (elapsed >= boundary) continue
            val progress = (elapsed - start).toFloat() / step.durationMs
            // Let the message settle before the actor drops the expression.
            if (staged && step.layers.isEmpty() && step.moves.isEmpty() && step.sound == null && !step.backdrop &&
                plan.route == null && plan.glyphPath == null && boundary - elapsed <= 160L && step.durationMs >= 300L &&
                step.effect in setOf(SceneEffect.TEXT_DISTORT, SceneEffect.TEXT_GLITCH) &&
                (step.face == SceneFace.SMILE || step.face == SceneFace.STARE)) {
                return SceneMoment(step.effect, EffectPhase.EXPRESSION, faceOnly = true, progress = progress)
            }
            return SceneMoment(step.effect, when (step.effect) {
                SceneEffect.PAUSE -> EffectPhase.NORMAL
                SceneEffect.TEXT_GLITCH -> EffectPhase.GLITCH
                SceneEffect.TEXT_DISTORT, SceneEffect.AVATAR_CLOSE_UP -> EffectPhase.DISTORT
                SceneEffect.ATMOSPHERE, SceneEffect.REPLY_VOID, SceneEffect.STRAY_TYPING,
                SceneEffect.PORTRAIT_ABSENCE, SceneEffect.EDGE_SHADOW, SceneEffect.DOT_ARRIVAL,
                SceneEffect.PORTRAIT_LAG, SceneEffect.IME_UNSETTLED, SceneEffect.HEADER_SHIFT, SceneEffect.TITLE_ROLL,
                SceneEffect.DIVIDER_SLIP, SceneEffect.COMPOSER_ECHO -> EffectPhase.EXPRESSION
                SceneEffect.AVATAR_FREEZE -> EffectPhase.FREEZE
                else -> EffectPhase.EXPRESSION
            }, progress = progress)
        }
        // Borrow only unused time. The final 300 ms always belong to normal recovery.
        val ending = plan.steps.last()
        if (staged && ending.face == SceneFace.STARE &&
            elapsed < minOf(boundaries.last() + 240L, durationMs - SceneRules.RECOVERY_MS)) {
            return SceneMoment(ending.effect, EffectPhase.EXPRESSION, faceOnly = true, progress = 1f)
        }
        return SceneMoment(phase = EffectPhase.RECOVER)
    }
}

/** Fixed-slot wire contract. NONE/0 is allowed only in unused trailing slots. */
object SceneWire {
    val keys = setOf("type", "durationMs", "intensity", "style") + (1..4).flatMap { listOf("step$it", "step${it}Ms") }
    val storyboardKeys = keys + setOf("delivery", "motif") + (1..4).flatMap { listOf("face$it", "screen$it") }
    fun parse(fields: Map<String, String>): ScenePlan? {
        val composed = fields.keys == storyboardKeys
        if (!composed && fields.keys != keys) return null
        fun token(key: String) = fields[key]?.trim('"')
        val delivery = if (composed) SceneDelivery.entries.find { it.name == token("delivery") } ?: return null else null
        val style = SceneStyle.entries.find { "\"${it.name}\"" == fields["style"] } ?: return null
        val steps = mutableListOf<SceneStep>(); var ended = false
        for (n in 1..4) {
            val duration = fields["step${n}Ms"]?.toLongOrNull() ?: return null
            if (token("step$n") == "NONE") {
                if (duration != 0L || (composed && (token("face$n") != "NONE" || token("screen$n") != "OFF"))) return null
                ended = true
                continue
            }
            if (ended) return null
            val effect = SceneEffect.entries.find { "\"${it.name}\"" == fields["step$n"] } ?: return null
            val face = if (composed) SceneFace.entries.find { it.name == token("face$n") } ?: return null else null
            val screen = token("screen$n")
            if (composed && screen !in setOf("OFF", "ON")) return null
            steps += SceneStep(effect, duration, face, backdrop = screen == "ON")
        }
        return ScenePlan(style, steps, delivery, token("motif")?.takeUnless { it == "NONE" })
    }
}

/** Authored rules for private usage scenes and scripted demos. Cloud chat scenes have no fallback. */
object ScriptedScenePlanner {
    fun propose(context: AbstractStoryContext): StoryProposal? {
        val c = context.director ?: return null
        val choices = c.styles.sortedBy { it.ordinal }.let { all -> all.filter { it != c.recentStyle }.ifEmpty { all } }
        val style = choices.getOrNull(((context.sequence - 1) % choices.size.coerceAtLeast(1)).toInt()) ?: return null
        if (style == SceneStyle.SIGNAL_LOSS && context.trigger == EventTrigger.CHAT && c.intensityLimit == 2 &&
            SceneEffect.TEXT_GLITCH in c.effects && SceneEffect.TEXT_DISTORT in c.effects) {
            val dim = if (SceneEffect.ATMOSPHERE in c.effects) "DIM" else "NONE"
            val wire = """{"style":"SIGNAL_LOSS","delivery":"DEADPAN","pace":"EVEN","opening":"TEXT_GLITCH__ORIGINAL","middle":"PAUSE__ORIGINAL","ending":"TEXT_DISTORT__STARE","glyph":"CURSOR","origin":"OPENING__REPLY","arrival":"ENDING__BUBBLE","arrivalAction":"$dim"}"""
            return CloudStoryboard.compile(wire, c.copy(recentOrders = emptyList(), scenes = emptyList())).proposal
        }
        if (style == SceneStyle.ECHO && context.trigger == EventTrigger.CHAT && c.intensityLimit == 2 &&
            SceneEffect.TEXT_GLITCH in c.effects && SceneEffect.TEXT_DISTORT in c.effects) {
            val echo = ScenePlan(style, listOf(
                SceneStep(SceneEffect.PAUSE, 400, SceneFace.ORIGINAL),
                SceneStep(SceneEffect.TEXT_GLITCH, 550, SceneFace.ORIGINAL),
                SceneStep(SceneEffect.TEXT_DISTORT, 850, SceneFace.ORIGINAL),
            ), SceneDelivery.DEADPAN)
            val duration = SceneRules.playbackDuration(echo)
            if (SceneRules.valid(echo, duration, 2, c)) return StoryProposal(EventType.DIRECTED_SCENE, duration, 2, echo)
        }
        val orders = listOf(
            listOf(SceneEffect.TEXT_DISTORT, SceneEffect.ATMOSPHERE, SceneEffect.AVATAR_FREEZE, SceneEffect.AVATAR_CLOSE_UP),
            listOf(SceneEffect.AVATAR_FREEZE, SceneEffect.TEXT_GLITCH, SceneEffect.TEXT_DISTORT, SceneEffect.AVATAR_CLOSE_UP),
            listOf(SceneEffect.TEXT_GLITCH, SceneEffect.ATMOSPHERE, SceneEffect.TEXT_DISTORT, SceneEffect.AVATAR_CLOSE_UP))
        var steps = orders[((context.sequence - 1) % orders.size).toInt()].filter { it in c.effects }.map {
            SceneStep(it, when (it) { SceneEffect.TEXT_DISTORT -> 700; SceneEffect.ATMOSPHERE -> 600; SceneEffect.AVATAR_CLOSE_UP -> 200; else -> 400 })
        }
        if (steps.size < 2 || steps.sumOf { it.durationMs } < 1200) steps = listOf(SceneStep(SceneEffect.AVATAR_FREEZE,600),SceneStep(SceneEffect.PAUSE,600))
        val plan = if (context.trigger == EventTrigger.CHAT && c.intensityLimit == 2) {
            val acted = steps.mapIndexed { index, step ->
                val face = when (index) {
                    steps.lastIndex -> SceneFace.STARE
                    0 -> SceneFace.SMILE
                    else -> SceneFace.ORIGINAL
                }
                step.copy(face = face)
            }
            ScenePlan(style, acted, SceneDelivery.DEADPAN)
        } else ScenePlan(style, steps)
        val total = steps.sumOf { it.durationMs } + SceneRules.RECOVERY_MS
        return if (SceneRules.valid(plan,total,c.intensityLimit,c)) StoryProposal(EventType.DIRECTED_SCENE,total,c.intensityLimit,plan) else null
    }
}
