package com.aislebyte.core

enum class ScenePace { EVEN, QUICKEN, LINGER }
enum class BackdropBeat { NONE, OPENING, MIDDLE, ACCENT, ENDING }
enum class StoryboardStatus {
    ACCEPTED, EMPTY_RESPONSE, MALFORMED_FIELDS, INVALID_CHOICE, DUPLICATE_EFFECT, REPEATED_ORDER, DISALLOWED, INVALID_TIMELINE,
}
data class StoryboardResult(val status: StoryboardStatus, val proposal: StoryProposal? = null, val correction: String? = null)

/** Optional test observation for one request. Contains no prompt, response or conversation data. */
class DirectorDraftTrial {
    var first: StoryboardStatus? = null
        internal set
    var validatedSteps: List<SceneStep> = emptyList()
        internal set
    var firstHint: String? = null
        internal set
    var correctedHint: String? = null
        internal set
    var reviewChoice: String? = null
    var correctionStarted = false
        internal set
    var corrected: StoryboardStatus? = null
        internal set
}

/** Translate the director's creative choices into a bounded local performance. No free text is executed. */
object CloudStoryboard {
    private val slots = listOf("opening", "middle", "accent", "ending")
    val optionalFields = listOf("middle", "accent", "emphasis", "backdrop", "motif", "glyph", "origin", "arrival", "arrivalAction", "motion", "layers", "route")
    fun optionalFieldsFor(context: DirectorContext): List<String> {
        val canMoveGlyph = context.intensityLimit == 2 && SceneEffect.TEXT_GLITCH in context.effects
        val canDecorate = context.intensityLimit == 2 && SceneEffect.ATMOSPHERE in context.effects
        return optionalFields.filter { key ->
            when (key) {
                "route" -> canDecorate && canMoveGlyph && context.trigger == EventTrigger.CHAT
                "layers" -> canDecorate && context.trigger == EventTrigger.CHAT
                "motion", "motif", "backdrop" -> canDecorate
                "glyph", "origin", "arrival" -> canMoveGlyph
                "arrivalAction" -> canMoveGlyph && canDecorate
                else -> true
            }
        }
    }

    private val required = setOf("style", "delivery", "pace", "opening", "ending")
    private val legacyTiming = slots + listOf("pace", "emphasis")
    fun programOptions(context: DirectorContext) = optionalFieldsFor(context).filterNot { it in legacyTiming }
    // Keep the free-form score whenever it can express capabilities unavailable in cue slots.
    fun usesCueSlots(context: DirectorContext) = programOptions(context).isEmpty() &&
        context.outlets.isEmpty() && context.effects.none { it.illusion == IllusionChannel.SOUND } &&
        context.effects.none { it in setOf(SceneEffect.STRAY_TYPING, SceneEffect.PORTRAIT_ABSENCE, SceneEffect.REPLY_VOID) }

    /**
     * A narrower request whose answer can only pick offered cues, used after a free-form draft is
     * rejected. It drops capabilities, never adds them, so its scenes stay valid for [context].
     */
    fun cueSlotContext(context: DirectorContext): DirectorContext? {
        if (usesCueSlots(context)) return null
        val freeForm = setOf(SceneEffect.TEXT_GLITCH, SceneEffect.ATMOSPHERE, SceneEffect.STRAY_TYPING,
            SceneEffect.PORTRAIT_ABSENCE, SceneEffect.REPLY_VOID)
        val limited = context.copy(effects = context.effects.filterNot {
            it in freeForm || it.illusion == IllusionChannel.SOUND
        }.toSet(), outlets = emptySet())
        return limited.takeIf { it.effects.count { effect -> effect.enabled } >= 2 && usesCueSlots(it) }
    }

    fun slotChoices(context: DirectorContext) = context.effects.filter { it.enabled }.flatMap { effect ->
        SceneFace.entries.map { face -> cue(effect, face) }
    }

    private val allowed = required + optionalFields + "program"
    private data class Cue(val effect: SceneEffect, val face: SceneFace)
    private val cues = SceneEffect.entries.flatMap { effect ->
        SceneFace.entries.map { face -> cue(effect, face) to Cue(effect, face) }
    }.toMap()

    fun cue(effect: SceneEffect, face: SceneFace) = "${effect.name}__${face.name}"

    /** One replacement of a complete rejected draft, within the original request's lifetime. */
    suspend fun compileWithCorrection(text: String?, context: DirectorContext, current: () -> Boolean,
        trial: DirectorDraftTrial? = null, replace: suspend (String) -> String?): StoryboardResult {
        val first = compile(text, context)
        trial?.first = first.status
        trial?.firstHint = first.correction
        trial?.validatedSteps = first.proposal?.scene?.steps.orEmpty()
        if (!current()) return StoryboardResult(StoryboardStatus.EMPTY_RESPONSE)
        if (first.proposal != null || text.isNullOrBlank() ||
            first.status == StoryboardStatus.DISALLOWED) return first
        val hint = first.correction ?: when (first.status) {
            StoryboardStatus.REPEATED_ORDER -> "Change the visible composition, such as its target or trajectory."
            StoryboardStatus.DUPLICATE_EFFECT -> "Use a different allowed effect for each beat, even when faces differ."
            StoryboardStatus.INVALID_TIMELINE -> "Check durations, enabled layers and route. Reserve the final 300ms."
            StoryboardStatus.MALFORMED_FIELDS -> "Use a flat JSON object containing only the offered fields."
            else -> "Check the typed field values against the program and layer grammar."
        }
        // Only echo fields from the bounded model-output grammar. Never forward arbitrary failed output.
        val parsed = StrictStoryParser.flatFields(text)
        val prior = parsed?.takeIf { allowed.containsAll(it.keys) }?.entries?.joinToString(",", "{", "}") {
            "\"${it.key}\":${it.value}"
        }
        val correction = "Return one corrected complete storyboard. $hint" +
            (prior?.let { " Prior model draft: $it" } ?: "")
        trial?.correctionStarted = true
        val result = replace(correction)
        if (!current()) return StoryboardResult(StoryboardStatus.EMPTY_RESPONSE)
        return compile(result, context).also {
            trial?.corrected = it.status
            trial?.correctedHint = it.correction
            trial?.validatedSteps = it.proposal?.scene?.steps.orEmpty()
        }
    }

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
        val hasProgram = "program" in fields
        val mandatory = if (hasProgram) setOf("style", "delivery", "program") else required
        if (!fields.keys.containsAll(mandatory) || !allowed.containsAll(fields.keys) ||
            (hasProgram && legacyTiming.any { it in fields }) ||
            fields.values.any { !it.startsWith('"') }) return StoryboardResult(StoryboardStatus.MALFORMED_FIELDS)
        fun value(key: String) = fields[key]?.removeSurrounding("\"")
        val invalid = StoryboardResult(StoryboardStatus.INVALID_CHOICE)
        val style = SceneStyle.entries.find { it.name == value("style") } ?: return invalid
        val score = if (hasProgram) {
            var hint = "program: use 2 to 4 distinct allowed PLAY instructions."
            SceneSandbox.score(value("program").orEmpty(), context) { hint = it }
                ?: return invalid.copy(correction = hint)
        } else null
        val pace = if (hasProgram) ScenePace.EVEN else ScenePace.entries.find { it.name == value("pace") } ?: return invalid
        val delivery = SceneDelivery.entries.find { it.name == value("delivery") } ?: return invalid
        val backdrop = BackdropBeat.entries.find { it.name == (value("backdrop") ?: "NONE") } ?: return invalid
        val decoratedSlot = slots.find { it.uppercase() == backdrop.name }
        val selected = linkedMapOf<String, Cue>()
        if (score != null) {
            val used = slots.take(score.beats.size - 1) + slots.last()
            for ((slot, beat) in used.zip(score.beats)) selected[slot] = Cue(beat.effect, requireNotNull(beat.face))
        } else for (slot in slots) {
            val token = value(slot)
            if (slot in optionalFields && (token == null || token == "NONE")) continue
            selected[slot] = cues[token] ?: return invalid.copy(correction = "$slot: choose one offered EFFECT__FACE token.")
        }
        if (context.trigger != EventTrigger.CHAT || style !in context.styles ||
            selected.values.any { !it.effect.enabled || (if (hasProgram) it.effect.capability else it.effect) !in context.effects } ||
            (decoratedSlot != null && SceneEffect.ATMOSPHERE !in context.effects))
            return StoryboardResult(StoryboardStatus.DISALLOWED)
        val effects = selected.values.map { it.effect }
        if (effects.distinct().size != effects.size) return StoryboardResult(StoryboardStatus.DUPLICATE_EFFECT)
        fun optional(key: String) = value(key)?.trim()?.takeUnless { it.isEmpty() || it == "NONE" }
        val activeSlots = selected.keys.toList()
        val slotList = activeSlots.joinToString { it.uppercase() }
        val emphasisToken = optional("emphasis")
        val emphasis = selected.keys.firstOrNull { it.uppercase() == emphasisToken }
        if (emphasisToken != null && emphasis == null) {
            return invalid.copy(correction = "emphasis: choose one of the populated slots ($slotList) or NONE.")
        }
        val glyphFields = listOf("glyph", "origin", "arrival", "arrivalAction")
        val glyphHint = "glyph/origin/arrival: set glyph, origin and arrival together using populated slots ($slotList) in chronological order with different anchors, or set all glyph fields to NONE."
        val path = if (glyphFields.any { optional(it) != null }) {
            if (context.intensityLimit != 2 || SceneEffect.TEXT_GLITCH !in context.effects) return StoryboardResult(StoryboardStatus.DISALLOWED)
            val glyph = SceneGlyph.entries.find { it.name == optional("glyph") } ?: return invalid.copy(correction = glyphHint)
            val origin = point(optional("origin"), activeSlots) ?: return invalid.copy(correction = glyphHint)
            val arrival = point(optional("arrival"), activeSlots) ?: return invalid.copy(correction = glyphHint)
            if (arrival.beat <= origin.beat || arrival.anchor == origin.anchor) return invalid.copy(correction = glyphHint)
            val action = optional("arrivalAction")
            if (action != null && action != "DIM") return invalid.copy(correction = "arrivalAction: use DIM or NONE.")
            if (action == "DIM" && SceneEffect.ATMOSPHERE !in context.effects) return StoryboardResult(StoryboardStatus.DISALLOWED)
            if (action == "DIM" && ((decoratedSlot != null && decoratedSlot != activeSlots[arrival.beat]) ||
                (SceneEffect.ATMOSPHERE in effects && effects[arrival.beat] != SceneEffect.ATMOSPHERE))) {
                return invalid.copy(correction = "arrivalAction: DIM cannot compete with another backdrop beat; match backdrop to arrival or set backdrop to NONE.")
            }
            GlyphPath(glyph, origin, arrival, dim = action == "DIM")
        } else null
        val route = optional("route")?.let {
            if ("route" !in optionalFieldsFor(context)) return StoryboardResult(StoryboardStatus.DISALLOWED)
            SceneRoute.parse(it) ?: return invalid.copy(correction = "route: match the offered stops (${activeSlots.size + 1} stops for ${activeSlots.size} beats) and geometry, or omit this optional field.")
        }
        val motion = optional("motion")?.let {
            if ("motion" !in optionalFieldsFor(context)) return StoryboardResult(StoryboardStatus.DISALLOWED)
            SurfaceProgram.parse(it, activeSlots) ?: return invalid.copy(correction = "motion: use SLOT:SURFACE:X:Y:PEAK for populated slots ($slotList), or omit motion.")
        }.orEmpty()
        val layers = optional("layers")?.let {
            if ("layers" !in optionalFieldsFor(context)) return StoryboardResult(StoryboardStatus.DISALLOWED)
            var issue = "layers: use only the offered operations, targets and populated slots ($slotList); at most 2 layers per beat and 6 in total."
            SceneSandbox.parse(it, selected.mapValues { entry -> entry.value.effect }, context.reusableTrace()) { issue = it }
                ?: return StoryboardResult(StoryboardStatus.INVALID_CHOICE, correction = issue)
        }.orEmpty()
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
            SceneStep(effect, score?.beats?.get(index)?.durationMs ?: duration, face,
                backdrop = (slot == decoratedSlot || (path?.dim == true && path.arrival.beat == index)) && SceneEffect.ATMOSPHERE !in effects,
                moves = motion[slot].orEmpty(), layers = layers[slot].orEmpty(), sound = score?.beats?.get(index)?.sound)
        }
        // Give the reader the remaining scene time to notice the initials without delaying recovery.
        val readingTime = (3000L - SceneRules.RECOVERY_MS - steps.sumOf { it.durationMs }).coerceAtLeast(0L)
        val readableSteps = steps.map { step ->
            if (step.effect == SceneEffect.ACROSTIC_REPLY && !step.backdrop) step.copy(durationMs = minOf(
                SceneRules.maxStepDuration(step.effect), step.durationMs + readingTime)) else step
        }
        val hasBackdrop = steps.any { it.backdrop || it.effect == SceneEffect.ATMOSPHERE }
        val motif = optional("motif")
        if (motif != null && motif.any { it != 'X' && it != 'O' }) {
            return invalid.copy(correction = "motif: use only X and O characters (25 letters) or omit motif.")
        }
        // Ornament is optional. A miscounted grid cannot discard an otherwise playable scene.
        val plan = ScenePlan(style, readableSteps, delivery, motif?.takeIf { hasBackdrop && it.length == 25 && 'X' in it }, path, score?.outlets, route)
        val greetingEcho = style == SceneStyle.ECHO && context.intensityLimit == 2 &&
            effects.indexOf(SceneEffect.TEXT_GLITCH) in 0 until effects.indexOf(SceneEffect.TEXT_DISTORT)
        val intensity = if (route != null || !score?.outlets.isNullOrEmpty() || layers.isNotEmpty() || motion.isNotEmpty() || steps.any { it.sound != null } || effects.any { it.chatAnomaly } || path != null || greetingEcho || hasBackdrop || SceneEffect.AVATAR_CLOSE_UP in effects) 2 else 1
        val total = SceneRules.playbackDuration(plan)
        if (!SceneRules.valid(plan, total, intensity, context)) {
            if (total > 3000L) {
                return StoryboardResult(StoryboardStatus.INVALID_TIMELINE, correction =
                    "Total beat durations plus 300ms recovery must not exceed 3000ms (max 2700ms across beats).")
            }
            if (plan.route != null && plan.glyphPath != null) {
                return StoryboardResult(StoryboardStatus.INVALID_TIMELINE, correction =
                    "Do not combine route with glyph/origin/arrival; choose one or omit both.")
            }
            if (plan.route != null && !plan.route.valid(plan.steps)) {
                return StoryboardResult(StoryboardStatus.INVALID_TIMELINE, correction =
                    "route: use ${plan.steps.size + 1} stops for ${plan.steps.size} beats, at least 300ms per beat (400ms for DIM/SLICE landing), and no CURSOR layer.")
            }
            for ((index, beat) in plan.steps.withIndex()) {
                val bad = beat.layers.indexOfFirst { !it.valid(beat.durationMs) || !it.allowed(context.effects) }
                if (bad >= 0) return StoryboardResult(StoryboardStatus.INVALID_TIMELINE, correction =
                    "layers: check target, capability and timing of layer ${bad + 1} in beat ${index + 1}. " +
                    "Allow 400ms per TRACE/WARP cycle, 200ms otherwise, inside its window; INPUT is cursor-only.")
            }
            if (plan.steps.sumOf { if (it.backdrop || it.effect == SceneEffect.ATMOSPHERE) it.durationMs else 0L } > 900L) {
                return StoryboardResult(StoryboardStatus.INVALID_TIMELINE, correction =
                    "Backdrop duration must not exceed 900ms.")
            }
            return StoryboardResult(StoryboardStatus.INVALID_TIMELINE)
        }
        if (context.repeats(plan)) return StoryboardResult(StoryboardStatus.REPEATED_ORDER)
        return StoryboardResult(StoryboardStatus.ACCEPTED, StoryProposal(EventType.DIRECTED_SCENE, total, intensity, plan))
    }
}
