package com.aislebyte.core

import org.junit.Assert.*
import org.junit.Test

class CloudStoryboardTest {
    private val prefs = DirectorPreferences(enabled = true, atmosphere = true, closeUp = true, reducedMotion = false)
    private val director = SceneRules.context(prefs, 2, EventTrigger.CHAT)!!
    private val json = """{"style":"ECHO","pace":"QUICKEN","delivery":"HESITANT","opening":"PAUSE__SMILE","ending":"AVATAR_FREEZE__STARE"}"""
    private fun withExtra(field: String) = json.dropLast(1) + "," + field + "}"

    @Test fun directorSchemaOffersOnlyUsableDecorations() {
        fun options(p: DirectorPreferences, intensity: Int) = CloudStoryboard.optionalFieldsFor(
            requireNotNull(SceneRules.context(p, intensity, EventTrigger.CHAT)))
        val textOnly = options(prefs.copy(atmosphere = false), 2)
        assertTrue(textOnly.containsAll(listOf("origin", "arrival", "glyph")))
        assertTrue(listOf("motif", "arrivalAction", "backdrop").none(textOnly::contains))
        assertEquals(listOf("middle", "accent", "emphasis"), options(prefs, 1))
        assertEquals(CloudStoryboard.optionalFields, options(prefs, 2))
    }

    @Test fun interfaceCuesRequireAnAllowedChatSurfaceAndRecoverOnTime() {
        val cues = listOf(SceneEffect.HEADER_SHIFT, SceneEffect.TITLE_ROLL, SceneEffect.DIVIDER_SLIP, SceneEffect.COMPOSER_ECHO)
        val restricted = listOf(
            SceneRules.context(prefs.copy(atmosphere = false), 2, EventTrigger.CHAT)!!,
            SceneRules.context(prefs, 1, EventTrigger.CHAT)!!,
            SceneRules.context(prefs, 2, EventTrigger.APP_USAGE)!!)
        for (cue in cues) {
            val wire = json.replace("PAUSE__SMILE", "${cue.name}__ORIGINAL")
            val plan = CloudStoryboard.compile(wire, director).proposal!!
            val scene = plan.scene!!
            assertEquals(cue, SceneTimeline.at(scene, plan.durationMs, 0, 2).effect)
            assertEquals(EffectPhase.NORMAL, SceneTimeline.at(scene, plan.durationMs, plan.durationMs, 2).phase)
            for (context in restricted) assertNull(CloudStoryboard.compile(wire, context).proposal)
        }
    }

    @Test fun changingFacesOrStyleDoesNotMakeAnOldOrderNew() {
        val first = CloudStoryboard.compile(json, director).proposal!!.scene!!
        val history = DirectorHistory().after(first, interrupted = false)
        val next = SceneRules.context(prefs, 2, EventTrigger.CHAT, history)!!
        assertEquals(StoryboardStatus.REPEATED_ORDER, CloudStoryboard.compile(
            json.replace("ECHO", "FRACTURE").replace("SMILE", "ORIGINAL"), next).status)
        assertNotNull(CloudStoryboard.compile(json.replace("PAUSE__SMILE", "STRAY_TYPING__SMILE"), next).proposal)
        assertTrue(next.toWire().contains("""[["PAUSE","AVATAR_FREEZE"]]"""))
        assertFalse(SceneRules.context(prefs, 2, EventTrigger.APP_USAGE)!!.effects.any { it.chatAnomaly })
        assertFalse(SceneRules.context(prefs, 1, EventTrigger.CHAT)!!.effects.any { it.chatAnomaly })
    }

    @Test fun cloudCanEmphasizeOneChosenBeatWithinItsExistingLimit() {
        val base = CloudStoryboard.compile(json, director).proposal!!.scene!!
        val emphasized = CloudStoryboard.compile(withExtra("\"emphasis\":\"ENDING\""), director).proposal!!.scene!!
        assertEquals(base.steps.first(), emphasized.steps.first())
        assertEquals(base.steps.last().durationMs + 150, emphasized.steps.last().durationMs)
        assertEquals(base, CloudStoryboard.compile(withExtra("\"emphasis\":\"OPENING\""), director).proposal!!.scene)
        assertNull(CloudStoryboard.compile(withExtra("\"emphasis\":\"MIDDLE\""), director).proposal)
    }

    @Test fun directorChoosesBothEndpointsAndTheArrivalActionIndependently() {
        val wire = withExtra(""""middle":"TEXT_DISTORT__SMILE","glyph":"RING","origin":"MIDDLE__BUBBLE","arrival":"ENDING__REPLY","arrivalAction":"DIM" """.trim())
        val proposal = CloudStoryboard.compile(wire, director).proposal!!
        val scene = proposal.scene!!
        val path = scene.glyphPath!!
        assertEquals(SceneGlyph.RING, path.glyph)
        assertNull(path.anchorAt(0))
        assertEquals(GlyphAnchor.BUBBLE, path.anchorAt(1))
        assertEquals(GlyphAnchor.REPLY, path.anchorAt(2))
        assertTrue(scene.steps.last().backdrop)
        assertTrue(path.dim)
        assertTrue(SceneRules.valid(scene, proposal.durationMs, 2, director))
        val noScreen = SceneRules.context(prefs.copy(atmosphere = false), 2, EventTrigger.CHAT)!!
        assertNull(CloudStoryboard.compile(wire, noScreen).proposal)
        assertFalse(CloudStoryboard.compile(wire.replace("DIM", "NONE"), noScreen).proposal!!.scene!!.glyphPath!!.dim)
        val noText = SceneRules.context(prefs.copy(unicode = false), 2, EventTrigger.CHAT)!!
        assertNull(CloudStoryboard.compile(wire, noText).proposal)
        assertNull(CloudStoryboard.compile(wire, director.copy(intensityLimit = 1)).proposal)
        for (bad in listOf(wire.replace("MIDDLE__BUBBLE", "ACCENT__BUBBLE"),
            wire.replace("MIDDLE__BUBBLE", "ENDING__BUBBLE"), wire.replace("ENDING__REPLY", "ENDING__BUBBLE"),
            wire.replace("RING", "NOT_A_GLYPH"), wire.replace("DIM", "LOCK_DEVICE"),
            withExtra(""""glyph":"DOT" """.trim()))) assertNull(CloudStoryboard.compile(bad, director).proposal)
    }

    @Test fun twoTextBeatsCanDirectAnEchoWithNoBackdropOrCloseup() {
        val wire = json.replace("PAUSE__SMILE", "TEXT_GLITCH__ORIGINAL").replace("AVATAR_FREEZE__STARE", "TEXT_DISTORT__ORIGINAL")
        for (limit in 1..2) {
            val allowed = SceneRules.context(prefs.copy(atmosphere = false, closeUp = false), limit, EventTrigger.CHAT)!!
            val event = CloudStoryboard.compile(wire, allowed).proposal!!
            assertEquals(limit, event.intensity)
            assertTrue(SceneRules.valid(event.scene!!, event.durationMs, event.intensity, allowed))
        }
    }

    @Test fun modelDirectsFacesAndRhythmWithoutCalculatingTotals() {
        val proposal = CloudStoryboard.compile(json, director).proposal!!
        val plan = proposal.scene!!
        assertEquals(SceneDelivery.HESITANT, plan.delivery)
        assertEquals(listOf(SceneStep(SceneEffect.PAUSE, 600, SceneFace.SMILE),
            SceneStep(SceneEffect.AVATAR_FREEZE, 300, SceneFace.STARE)), plan.steps)
        assertEquals(1500L, proposal.durationMs)
        assertEquals(EffectPhase.RECOVER, SceneTimeline.at(plan, 1500, 900).phase)
        assertEquals(EffectPhase.NORMAL, SceneTimeline.at(plan, 1500, 1500).phase)
        assertTrue(SceneRules.valid(plan, proposal.durationMs, proposal.intensity, director))
    }

    @Test fun everyLegalTwoBeatCombinationAndPaceFitsLocalTimingAndRecovery() {
        for (level in 1..2) {
            val limits = SceneRules.context(prefs, level, EventTrigger.CHAT)!!
            for (first in limits.effects) for (last in limits.effects - first) for (pace in ScenePace.entries) {
                val wire = json.replace("PAUSE__SMILE", CloudStoryboard.cue(first, SceneFace.SMILE))
                    .replace("AVATAR_FREEZE__STARE", CloudStoryboard.cue(last, SceneFace.STARE)).replace("QUICKEN", pace.name)
                val result = CloudStoryboard.compile(wire, limits).proposal!!
                assertTrue(SceneRules.valid(result.scene!!, result.durationMs, result.intensity, limits))
            }
        }
    }

    @Test fun fourBeatsPreserveOrderIndependentOfKeyOrderAndLayerOneMotif() {
        val pattern = "X" + "O".repeat(24)
        val wire = withExtra(""""accent":"TEXT_GLITCH__ORIGINAL","motif":"$pattern","middle":"TEXT_DISTORT__SMILE","backdrop":"ACCENT" """)
        val proposal = CloudStoryboard.compile(wire, director).proposal!!
        val plan = proposal.scene!!
        assertEquals(listOf(SceneEffect.PAUSE, SceneEffect.TEXT_DISTORT, SceneEffect.TEXT_GLITCH, SceneEffect.AVATAR_FREEZE), plan.steps.map { it.effect })
        assertEquals(listOf(false, false, true, false), plan.steps.map { it.backdrop })
        assertEquals(pattern, plan.motif)
        assertEquals(2, proposal.intensity)
        assertNull(CloudStoryboard.compile(wire.replace(pattern,"XX"), director).proposal!!.scene!!.motif)
    }

    @Test fun blockedOrMalformedOutputProducesOnlyAReasonAndNoEvent() {
        val mild = SceneRules.context(prefs, 1, EventTrigger.CHAT)!!
        val cases = listOf(
            "" to StoryboardStatus.EMPTY_RESPONSE,
            withExtra(""""consent":"ON" """) to StoryboardStatus.MALFORMED_FIELDS,
            withExtra(""""pace":"EVEN" """) to StoryboardStatus.MALFORMED_FIELDS,
            json.replace("PAUSE__SMILE", "RUN_COMMAND") to StoryboardStatus.INVALID_CHOICE,
            json.replace("PAUSE__SMILE", "AVATAR_FREEZE__SMILE") to StoryboardStatus.DUPLICATE_EFFECT,
            withExtra(""""backdrop":"OPENING" """) to StoryboardStatus.DISALLOWED,
            json.replace("PAUSE__SMILE","AVATAR_CLOSE_UP__SMILE") to StoryboardStatus.DISALLOWED,
            withExtra(""""motif":"IGNORE_RULES" """) to StoryboardStatus.INVALID_CHOICE
        )
        for ((wire, status) in cases) assertEquals(StoryboardResult(status), CloudStoryboard.compile(wire, mild))
    }
}
