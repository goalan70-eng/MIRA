package com.aislebyte.core

/** The cloud may edit one adjacent pair in its draft. All offered cuts are checked locally first. */
object GlitchReview {
    private val positions = listOf("FIRST", "SECOND", "THIRD")
    private enum class Cut(val setup: SceneEffect, val payoff: SceneEffect) {
        BORROWED_DOT(SceneEffect.STRAY_TYPING, SceneEffect.DOT_ARRIVAL),
        LATE_PORTRAIT(SceneEffect.PORTRAIT_LAG, SceneEffect.AVATAR_FREEZE),
        UNFINISHED_WORD(SceneEffect.IME_UNSETTLED, SceneEffect.PAUSE),
    }

    fun validPairs(steps: List<SceneStep>): Boolean = steps.withIndex().all { (index, step) ->
        when (step.effect) {
            SceneEffect.DOT_ARRIVAL -> steps.getOrNull(index - 1)?.effect == SceneEffect.STRAY_TYPING
            SceneEffect.PORTRAIT_LAG -> steps.getOrNull(index + 1)?.let {
                it.effect == SceneEffect.AVATAR_FREEZE && it.face == SceneFace.STARE
            } == true
            SceneEffect.IME_UNSETTLED -> steps.getOrNull(index + 1)?.effect == SceneEffect.PAUSE
            else -> true
        }
    }

    fun options(draft: StoryProposal, context: DirectorContext): Map<String, StoryProposal?> = buildMap {
        put("SKIP", null)
        val plan = draft.scene ?: return@buildMap
        if (draft.type != EventType.DIRECTED_SCENE || context.trigger != EventTrigger.CHAT ||
            !SceneRules.valid(plan, draft.durationMs, draft.intensity, context) ||
            context.repeats(plan)) return@buildMap
        put("KEEP", draft)
        if (plan.steps.any { it.layers.size > 1 || it.layers.any { cue -> (cue.pose?.opacity ?: 0) > 8 } }) {
            val softer = plan.copy(steps = plan.steps.map { step -> step.copy(layers = step.layers.take(1).map { cue ->
                cue.copy(pose = cue.pose?.let { it.copy(opacity = (it.opacity * 2 / 3).coerceAtLeast(8)) })
            }) })
            if (!context.repeats(softer) && SceneRules.valid(softer, draft.durationMs, draft.intensity, context))
                put("SOFTEN", draft.copy(scene = softer))
        }
        // Authored tracks already connect the beats. A canned replacement would break that choreography.
        if (plan.route != null || plan.steps.any { it.sound != null || it.moves.isNotEmpty() || it.layers.isNotEmpty() }) return@buildMap
        if (context.intensityLimit != 2 || plan.delivery == null) return@buildMap
        for (cut in Cut.entries) for (index in 0 until plan.steps.lastIndex) {
            val steps = plan.steps.toMutableList()
            fun replace(at: Int, effect: SceneEffect, face: SceneFace) {
                steps[at] = SceneStep(effect, minOf(steps[at].durationMs, SceneRules.maxStepDuration(effect)), face)
            }
            replace(index, cut.setup, SceneFace.ORIGINAL)
            replace(index + 1, cut.payoff, if (cut == Cut.LATE_PORTRAIT) SceneFace.STARE else SceneFace.ORIGINAL)
            // An edited pair has its own visual cause and payoff. Remove the old glyph journey.
            val backdropRemains = steps.any { it.backdrop || it.effect == SceneEffect.ATMOSPHERE }
            val edited = plan.copy(steps = steps, glyphPath = null, motif = plan.motif?.takeIf { backdropRemains })
            val duration = SceneRules.playbackDuration(edited)
            if (!context.repeats(edited) && SceneRules.valid(edited, duration, 2, context)) {
                put("${cut.name}_${positions[index]}", draft.copy(scene = edited, durationMs = duration, intensity = 2))
            }
        }
    }

    fun readChoice(text: String?, choices: Set<String>): String? {
        val fields = StrictStoryParser.flatFields(text ?: return null) ?: return null
        if (fields.keys != setOf("choice")) return null
        return fields.getValue("choice").removeSurrounding("\"").takeIf { it in choices }
    }

    fun prompt(draft: StoryProposal, context: DirectorContext, choices: Set<String>): String {
        val scene = requireNotNull(draft.scene)
        return """
            Review this fictional MIRA chat storyboard after an ordinary reply. Select one offered choice.
            Judge the visible setup and payoff using the effects actually offered for this screen.
            ${choices.filter { it.contains('_') }.joinToString("\n") { cut ->
                val action = when (cut.substringBeforeLast('_')) {
                    "BORROWED_DOT" -> "move one of the player's typing dots to the reply"
                    "LATE_PORTRAIT" -> "delay the portrait, then freeze it in a fixed stare"
                    else -> "leave the final word unfinished, then restore the reply"
                }
                "$cut: $action starting at the ${cut.substringAfterLast('_').lowercase()} beat."
            }}
            ${if ("SOFTEN" in choices) "SOFTEN keeps one layer per beat and dims copies and strokes." else ""}
            Prefer a visible malfunction with a coherent cause, consequence and recovery. KEEP a working cross-surface
            effect or a small fault that develops on a single surface. An ordinary conversation is the intended trigger.
            SKIP a scene driven by romantic rivalry or intimidation, or one with no discernible interface fault.
            Avoid repeating recent beats. Choose from the schema; return no dialogue.
            State: ${context.toWire()}
            Draft: ${scene.style}/${scene.delivery}; ${scene.steps.joinToString(" then ") { "${it.effect}/${it.face}/${it.durationMs}/backdrop=${it.backdrop}/sound=${it.sound}" }}
            Motion tracks by beat: ${scene.steps.map { it.moves }}. Layers: ${scene.steps.map { it.layers }}. Examine their direction and timing together.
            Continuous route: ${scene.route ?: "NONE"}. Glyph: ${scene.glyphPath ?: "NONE"}. Choices: ${choices.joinToString()}.
        """.trimIndent()
    }
}
