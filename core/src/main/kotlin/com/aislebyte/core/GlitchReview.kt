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
            plan.steps.map { it.effect } in context.recentOrders) return@buildMap
        put("KEEP", draft)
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
            if (steps.map { it.effect } !in context.recentOrders && SceneRules.valid(edited, duration, 2, context)) {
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
            Ask what the player would suspect: who is typing, why the portrait is late, or why a received word is still forming.
            BORROWED_DOT shows three typing dots on the player's side, then leaves two as one appears on the reply.
            LATE_PORTRAIT holds the listening face, then catches up with a fixed stare.
            UNFINISHED_WORD briefly unsets the final Korean syllable or adds a typing cursor, then restores the reply.
            FIRST/SECOND/THIRD is where the two-beat cut starts. Other beats keep their order.
            A cut drops the previous glyph route and clears backdrops on the edited pair.
            Prefer a cut when it gives the anomaly a clearer cause. KEEP a coherent draft; SKIP an unsuitable scene.
            Avoid repeating recent beats. Choose from the schema; return no dialogue.
            State: ${context.toWire()}
            Draft: ${scene.style}/${scene.delivery}; ${scene.steps.joinToString(" then ") { "${it.effect}/${it.face}/${it.durationMs}/backdrop=${it.backdrop}" }}
            Glyph: ${scene.glyphPath ?: "NONE"}. Choices: ${choices.joinToString()}.
        """.trimIndent()
    }
}
