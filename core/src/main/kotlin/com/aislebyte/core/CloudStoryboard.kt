package com.aislebyte.core

enum class ScenePace { EVEN, QUICKEN, LINGER }
enum class BackdropBeat { NONE, OPENING, MIDDLE, ACCENT, ENDING }
enum class StoryboardStatus {
    ACCEPTED, EMPTY_RESPONSE, MALFORMED_FIELDS, INVALID_CHOICE, DUPLICATE_EFFECT, REPEATED_ORDER, DISALLOWED, INVALID_TIMELINE,
}
data class StoryboardResult(val status: StoryboardStatus, val proposal: StoryProposal? = null)

/** Translate the director's creative choices into a bounded local performance. No free text is executed. */
object CloudStoryboard {
    private val slots = listOf("opening", "middle", "accent", "ending")
    val optionalFields = listOf("middle", "accent", "emphasis", "backdrop", "motif", "glyph", "origin", "arrival", "arrivalAction")
    fun optionalFieldsFor(context: DirectorContext): List<String> {
        val canMoveGlyph = context.intensityLimit == 2 && SceneEffect.TEXT_GLITCH in context.effects
        val canDecorate = context.intensityLimit == 2 && SceneEffect.ATMOSPHERE in context.effects
        return optionalFields.filter { key ->
            when (key) {
                "motif", "backdrop" -> canDecorate
                "glyph", "origin", "arrival" -> canMoveGlyph
                "arrivalAction" -> canMoveGlyph && canDecorate
                else -> true
            }
        }
    }

    private val required = setOf("style", "delivery", "pace", "opening", "ending")
    private val allowed = required + optionalFields
    private data class Cue(val effect: SceneEffect, val face: SceneFace)
    private val cues = SceneEffect.entries.flatMap { effect ->
        SceneFace.entries.map { face -> cue(effect, face) to Cue(effect, face) }
    }.toMap()

    fun cue(effect: SceneEffect, face: SceneFace) = "${effect.name}__${face.name}"

    val glyphPoints = slots.flatMap { slot -> GlyphAnchor.entries.map { "${slot.uppercase()}__${it.name}" } }

    private fun point(token: String?, activeSlots: List<String>): GlyphPoint? {
        if (token !in glyphPoints) return null
        val parts = requireNotNull(token).split("__")
        val beat = activeSlots.indexOf(parts.first().lowercase())
        return if (beat < 0) null else GlyphPoint(beat, GlyphAnchor.valueOf(parts.last()))
    }

    fun compile(text: String?, context: DirectorContext): StoryboardResult {
        if (text.isNullOrBlank()) return StoryboardResult(StoryboardStatus.EMPTY_RESPONSE)
        val fields = StrictStoryParser.flatFields(text) ?: return StoryboardResult(StoryboardStatus.MALFORMED_FIELDS)
        if (!fields.keys.containsAll(required) || !allowed.containsAll(fields.keys) ||
            fields.values.any { !it.startsWith('"') }) return StoryboardResult(StoryboardStatus.MALFORMED_FIELDS)
        fun value(key: String) = fields[key]?.removeSurrounding("\"")
        val invalid = StoryboardResult(StoryboardStatus.INVALID_CHOICE)
        val style = SceneStyle.entries.find { it.name == value("style") } ?: return invalid
        val pace = ScenePace.entries.find { it.name == value("pace") } ?: return invalid
        val delivery = SceneDelivery.entries.find { it.name == value("delivery") } ?: return invalid
        val backdrop = BackdropBeat.entries.find { it.name == (value("backdrop") ?: "NONE") } ?: return invalid
        val decoratedSlot = slots.find { it.uppercase() == backdrop.name }
        val selected = linkedMapOf<String, Cue>()
        for (slot in slots) {
            val token = value(slot)
            if (slot in optionalFields && (token == null || token == "NONE")) continue
            selected[slot] = cues[token] ?: return invalid
        }
        if (context.trigger != EventTrigger.CHAT || style !in context.styles ||
            selected.values.any { !it.effect.enabled || it.effect !in context.effects } ||
            (decoratedSlot != null && SceneEffect.ATMOSPHERE !in context.effects))
            return StoryboardResult(StoryboardStatus.DISALLOWED)
        val effects = selected.values.map { it.effect }
        if (effects.distinct().size != effects.size) return StoryboardResult(StoryboardStatus.DUPLICATE_EFFECT)
        if (effects in context.recentOrders) return StoryboardResult(StoryboardStatus.REPEATED_ORDER)
        fun optional(key: String) = value(key)?.takeUnless { it == "NONE" }
        val emphasisToken = optional("emphasis")
        val emphasis = selected.keys.firstOrNull { it.uppercase() == emphasisToken }
        if (emphasisToken != null && emphasis == null) return invalid
        val glyphFields = listOf("glyph", "origin", "arrival", "arrivalAction")
        val path = if (glyphFields.any { optional(it) != null }) {
            if (context.intensityLimit != 2 || SceneEffect.TEXT_GLITCH !in context.effects) return StoryboardResult(StoryboardStatus.DISALLOWED)
            val glyph = SceneGlyph.entries.find { it.name == optional("glyph") } ?: return invalid
            val activeSlots = selected.keys.toList()
            val origin = point(optional("origin"), activeSlots) ?: return invalid
            val arrival = point(optional("arrival"), activeSlots) ?: return invalid
            if (arrival.beat <= origin.beat || arrival.anchor == origin.anchor) return invalid
            val action = optional("arrivalAction")
            if (action != null && action != "DIM") return invalid
            if (action == "DIM" && SceneEffect.ATMOSPHERE !in context.effects) return StoryboardResult(StoryboardStatus.DISALLOWED)
            if (action == "DIM" && ((decoratedSlot != null && decoratedSlot != activeSlots[arrival.beat]) ||
                (SceneEffect.ATMOSPHERE in effects && effects[arrival.beat] != SceneEffect.ATMOSPHERE))) return invalid
            GlyphPath(glyph, origin, arrival, dim = action == "DIM")
        } else null
        val steps = selected.entries.mapIndexed { index, (slot, choice) ->
            val (effect, face) = choice
            val ramp = 300L * index / (selected.size - 1)
            val timing = when (pace) {
                ScenePace.EVEN -> 500L
                ScenePace.QUICKEN -> 600L - ramp
                ScenePace.LINGER -> 300L + ramp
            }
            val base = if (effect == SceneEffect.AVATAR_CLOSE_UP) 200L else timing
            val duration = if (slot == emphasis) minOf(base + 150L, SceneRules.maxStepDuration(effect)) else base
            SceneStep(effect, duration, face,
                backdrop = (slot == decoratedSlot || (path?.dim == true && path.arrival.beat == index)) && SceneEffect.ATMOSPHERE !in effects)
        }
        // Give the reader the remaining scene time to notice the initials without delaying recovery.
        val readingTime = (3000L - SceneRules.RECOVERY_MS - steps.sumOf { it.durationMs }).coerceAtLeast(0L)
        val readableSteps = steps.map { step ->
            if (step.effect == SceneEffect.ACROSTIC_REPLY && !step.backdrop) step.copy(durationMs = minOf(
                SceneRules.maxStepDuration(step.effect), step.durationMs + readingTime)) else step
        }
        val hasBackdrop = steps.any { it.backdrop || it.effect == SceneEffect.ATMOSPHERE }
        val motif = value("motif")?.takeUnless { it == "NONE" }
        if (motif != null && motif.any { it != 'X' && it != 'O' }) return invalid
        // Ornament is optional. A miscounted grid cannot discard an otherwise playable scene.
        val plan = ScenePlan(style, readableSteps, delivery, motif?.takeIf { hasBackdrop && it.length == 25 && 'X' in it }, path)
        val greetingEcho = style == SceneStyle.ECHO && context.intensityLimit == 2 &&
            effects.indexOf(SceneEffect.TEXT_GLITCH) in 0 until effects.indexOf(SceneEffect.TEXT_DISTORT)
        val intensity = if (effects.any { it.chatAnomaly } || path != null || greetingEcho || hasBackdrop || SceneEffect.AVATAR_CLOSE_UP in effects) 2 else 1
        val total = SceneRules.playbackDuration(plan)
        if (!SceneRules.valid(plan, total, intensity, context)) return StoryboardResult(StoryboardStatus.INVALID_TIMELINE)
        return StoryboardResult(StoryboardStatus.ACCEPTED, StoryProposal(EventType.DIRECTED_SCENE, total, intensity, plan))
    }
}
