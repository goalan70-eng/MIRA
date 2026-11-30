package com.aislebyte.core

import org.junit.Assert.*
import org.junit.Test

class CloudStoryboardTest {
    private val prefs = DirectorPreferences(enabled = true, atmosphere = true, closeUp = true, reducedMotion = false)
    private val director = SceneRules.context(prefs, 2, EventTrigger.CHAT)!!
    private val json = """{"style":"ECHO","pace":"QUICKEN","delivery":"HESITANT","opening":"PAUSE__SMILE","ending":"AVATAR_FREEZE__STARE"}"""
    private fun withExtra(field: String) = json.dropLast(1) + "," + field + "}"

    @Test fun restrictedRequestOffersOnlyPlayableCueSlots() {
        val limited = director.copy(effects = setOf(
            SceneEffect.HEADER_SHIFT, SceneEffect.TITLE_ROLL, SceneEffect.DIVIDER_SLIP, SceneEffect.COMPOSER_ECHO,
            SceneEffect.BUBBLE_DRIFT, SceneEffect.TYPE_LURCH, SceneEffect.PORTRAIT_CREEP, SceneEffect.TERMINAL_RESET,
        ))
        val request = SceneDirectorPrompt.build(AbstractStoryContext(Stage.OBSESSION, Emotion.CALM, 2, 1, limited))
        assertTrue(CloudStoryboard.usesCueSlots(limited))
        assertFalse(request.contains("PLAY:"))
        assertFalse(request.contains("TRACE"))
        assertFalse(request.contains("AVATAR_FREEZE"))
        assertFalse(CloudStoryboard.usesCueSlots(director))
        assertFalse(CloudStoryboard.usesCueSlots(limited.copy(effects = limited.effects + SceneEffect.STRAY_TYPING)))
        assertFalse(CloudStoryboard.usesCueSlots(limited.copy(outlets = setOf(SceneOutlet.NOTICE))))
        val choices = CloudStoryboard.slotChoices(limited)
        assertEquals(24, choices.size)
        for (start in choices) for (end in choices) {
            val draft = json.replace("PAUSE__SMILE", start).replace("AVATAR_FREEZE__STARE", end)
            val compiled = CloudStoryboard.compile(draft, limited)
            if (start.substringBefore("__") == end.substringBefore("__")) {
                assertEquals(StoryboardStatus.DUPLICATE_EFFECT, compiled.status)
            } else {
                val plan = requireNotNull(compiled.proposal)
                assertTrue(SceneRules.valid(plan.scene!!, plan.durationMs, plan.intensity, limited))
                val options = GlitchReview.options(plan, limited)
                assertEquals(setOf("KEEP", "SKIP"), options.keys)
                assertFalse(GlitchReview.prompt(plan, limited, options.keys).contains("BORROWED_DOT"))
                assertNull(options.getValue("SKIP"))
            }
        }
    }

    @Test fun invalidProgramTellsTheDirectorWhichInstructionToRepair() = kotlinx.coroutines.test.runTest {
        val trial = DirectorDraftTrial()
        val good = program("PLAY:PAUSE:ORIGINAL:400; PLAY:AVATAR_FREEZE:STARE:500")
        val result = CloudStoryboard.compileWithCorrection(good.replace("500", "850"), director, { true }, trial) { hint ->
            assertTrue(hint.contains("instruction 2"))
            assertTrue(hint.contains("100..600"))
            good
        }
        assertTrue(trial.firstHint!!.contains("instruction 2"))
        assertEquals(StoryboardStatus.ACCEPTED, result.status)
        assertNull(trial.correctedHint)
        assertNull(CloudStoryboard.compile(good.replace("AVATAR_FREEZE", "UNLISTED"), director).proposal)
    }

    @Test fun continuousRouteKeepsEndpointsWhenTheLocalPerformerTrimsTheMiddle() {
        val base = program("PLAY:PAUSE:ORIGINAL:500;PLAY:TEXT_DISTORT:SMILE:500;PLAY:AVATAR_FREEZE:ORIGINAL:500")
        val route = "RING__LEFT__DRAFTING__SLICE__TITLE__REPLY__AVATAR__TITLE"
        fun compile(spec: String, ctx: DirectorContext = director, extra: String = "") =
            CloudStoryboard.compile(base.dropLast(1) + ""","route":"$spec"$extra}""", ctx).proposal
        val proposal = requireNotNull(compile(route))
        val line = ScenePerformance.parse("PLAY 1:300 3:400 QUIET")!!.stage(proposal, director)!!.scene!!.route!!
        assertEquals(listOf(LayerTarget.TITLE, LayerTarget.AVATAR, LayerTarget.TITLE), line.stops)
        assertEquals(RouteBend.LINE, line.bend)
        assertEquals(RouteArrival.NONE, line.arrival)
        assertEquals(SceneGlyph.RING, line.glyph)
        assertTrue(line.condition.matches(true))
        assertFalse(line.condition.matches(false))
        assertNull(ScenePerformance.parse("PLAY 1:300 3:300")!!.stage(proposal, director))
        assertNull(compile(route, director.copy(effects = director.effects - SceneEffect.AVATAR_CLOSE_UP)))
        assertNull(compile(route, director.copy(effects = director.effects - SceneEffect.TEXT_GLITCH)))
        assertNull(compile(route, director.copy(effects = director.effects - SceneEffect.ATMOSPHERE)))
        assertNull(compile(route, director.copy(trigger = EventTrigger.APP_USAGE)))
        for (bad in listOf(route.replace("LEFT","EXEC"), route.substringBeforeLast("__"), route + "__INPUT",
            route.replace("AVATAR__TITLE","AVATAR__INPUT"), route.replace("REPLY__AVATAR","TITLE__TITLE"))) assertNull(bad, compile(bad))
        assertNull(compile(route, extra = ""","layers":"OPENING:CURSOR:TITLE:REPLY:ALWAYS:0:100:1" """.trimEnd()))
        assertNull(compile(route, extra = ""","glyph":"DOT","origin":"OPENING__REPLY","arrival":"ENDING__BUBBLE" """.trimEnd()))
        assertNotNull(compile(route.replace("TITLE__REPLY", "TITLE__TITLE")))
    }

    @Test fun routeImpactsFollowTheSurvivingWaypointsAndLocalTimingBudget() {
        val wire = program("PLAY:PAUSE:ORIGINAL:500;PLAY:TEXT_DISTORT:SMILE:500;PLAY:AVATAR_FREEZE:ORIGINAL:500")
        val path = "DOT__LINE__READING__NONE__TITLE__REPLY_RIGHT_SLICE_EARLY__AVATAR_LEFT_DIM_LATE__TITLE"
        fun compile(route: String, ctx: DirectorContext = director) =
            CloudStoryboard.compile(wire.dropLast(1) + ""","route":"$route"}""", ctx).proposal
        val draft = requireNotNull(compile(path))
        val route = draft.scene!!.route!!
        val first = route.leg(0)
        assertEquals(RouteBend.RIGHT, first.bend)
        assertEquals(1f, first.travelAt(.4f), .001f)
        assertNull(first.arrivalLayer()!!.phase(.4f))
        assertEquals(.5f, first.arrivalLayer()!!.phase(.7f)!!, .001f)
        assertFalse(first.arrivalLayer()!!.enabled(true))
        assertEquals(60, route.leg(1).arrivalLayer()!!.start)
        assertNull(route.leg(2).arrivalLayer())
        val cut = ScenePerformance.parse("PLAY 1:500 3:300")!!.stage(draft, director)!!.scene!!.route!!
        assertEquals(LayerTarget.AVATAR, cut.leg(0).to)
        assertEquals(RouteArrival.DIM, cut.leg(0).arrival)
        assertEquals(ImpactTiming.LATE, cut.leg(0).timing)
        assertNull(ScenePerformance.parse("PLAY 1:499 3:300")!!.stage(draft, director))
        val quiet = ScenePerformance.parse("PLAY 1:300 3:300 QUIET")!!.stage(draft, director)!!.scene!!.route!!
        assertTrue(quiet.impacts.isEmpty())
        assertEquals(RouteBend.LINE, quiet.leg(0).bend)
        assertNull(compile(path, director.copy(effects = director.effects - SceneEffect.AVATAR_CLOSE_UP)))
        for (bad in listOf(path.replace("__NONE__", "__DIM__"), path.replace("REPLY_RIGHT", "INPUT_RIGHT"),
            path.replace("REPLY_RIGHT", "FIELD_RIGHT"), path.replace("RIGHT_SLICE", "STEER_SLICE"),
            path.replace("SLICE_EARLY", "OPEN_EARLY"), path.replace("DIM_LATE", "DIM_FAST"),
            path.replace("TITLE__", "TITLE_LEFT_DIM_MID__"), path + "_LINE_DIM_MID"))
            assertNull(bad, compile(bad))
    }

    @Test fun authoredArtworkCompilesThroughTheDirectorAndLocalCut() {
        val pose = "12X0X-8X110X45X60"
        val line = "OPENING:TRACE:FIELD:FIELD:READING:0:100:1:10X15X60X45:$pose:ASH:0X8P3X2P10X7"
        val warp = "ENDING:WARP:REPLY:REPLY:ALWAYS:0:100:1:10X5X90X25:$pose"
        val wire = program("PLAY:PAUSE:ORIGINAL:500;PLAY:AVATAR_FREEZE:STARE:500")
        fun compile(layers: String, ctx: DirectorContext = director) =
            CloudStoryboard.compile(wire.dropLast(1) + ""","layers":"$layers"}""", ctx).proposal
        val proposal = requireNotNull(compile("$line;$warp"))
        val staged = ScenePerformance.parse("PLAY 1:400 2:480")!!.stage(proposal, director)!!.scene!!
        val shape = staged.steps.first().layers.single()
        assertEquals(listOf(TracePoint(0, 8), TracePoint(3, 2), TracePoint(10, 7)), shape.trace!!.points)
        assertTrue(shape.enabled(false))
        assertFalse(shape.enabled(true))
        val transform = staged.steps.last().layers.single().pose!!
        assertEquals(1f, transform.weight(.6f), .0001f)
        assertEquals(0f, transform.weight(1f), .0001f)
        assertNull(ScenePerformance.parse("PLAY 1:399 2:480")!!.stage(proposal, director))
        assertNull(compile(line, director.copy(effects = director.effects - SceneEffect.ATMOSPHERE)))
        for (invalid in listOf(line.replace("FIELD","INPUT"), warp.replace("REPLY","FIELD"),
            line.replace("0X8P3X2P10X7","10X20P3X2"), line.replace("0X8P3X2P10X7","0X8P0X8"),
            line.replace("0X8P3X2P10X7", List(9) { "${it}X0" }.joinToString("P")),
            line.replace("ASH","WHITE"), warp.replace(pose,"0X0X0X100X45X60"),
            warp.replace(pose,"26X0X0X100X45X60"), warp.replace(pose,"0X0X21X100X45X60"),
            warp.replace(pose,"0X0X0X200X45X60"), warp.replace(pose,"12X0X0X100X99X60"),
            line.substringBeforeLast(':'), line.replace("TRACE","DIM"), warp.replace("WARP","TRACE")))
            assertNull(invalid, compile(invalid))
        assertFalse(SceneRoute(SceneGlyph.DOT, RouteBend.LINE, LayerWhen.ALWAYS, RouteArrival.NONE,
            listOf(LayerTarget.TITLE, LayerTarget.FIELD, LayerTarget.REPLY)).valid(staged.steps))
    }

    @Test fun authoredStrokeCanChangeShapeTwiceButNeverLoseItsSourceInALocalCut() {
        val wire = program("PLAY:PAUSE:ORIGINAL:500;PLAY:TEXT_DISTORT:SMILE:500;PLAY:AVATAR_FREEZE:STARE:500")
        val rect = "10X10X70X40"
        val opening = "OPENING:TRACE:TITLE:TITLE:DRAFTING:0:100:1:$rect:0X0X0X100X50X50:ASH:0X2P4X2P10X2:WRITE"
        val middle = "MIDDLE:MORPH:OPENING:REPLY:$rect:0X8P4X3P10X8"
        val ending = "ENDING:MORPH:MIDDLE:FIELD:$rect:0X4P5X8P10X4"
        fun compile(vararg cues: String) = CloudStoryboard.compile(wire.dropLast(1) +
            ""","layers":"${cues.joinToString(";")}"}""", director).proposal
        val proposal = requireNotNull(compile(opening, middle, ending))
        val scene = ScenePerformance.parse("PLAY 1:400 2:450 3:400")!!.stage(proposal, director)!!.scene!!
        val layers = scene.steps.map { it.layers.single() }
        assertEquals(StrokePlayback.WRITE, layers.first().trace!!.playback)
        assertEquals(layers[0].trace!!.points, layers[1].trace!!.origin!!.points)
        assertEquals(layers[1].trace!!.points, layers[2].trace!!.origin!!.points)
        assertEquals(SceneEffect.TEXT_DISTORT, layers[2].trace!!.origin!!.beat)
        assertTrue(layers.all { it.enabled(true) && !it.enabled(false) })
        assertNull(ScenePerformance.parse("PLAY 1:400 3:400")!!.stage(proposal, director))
        val history = SceneRules.context(prefs, 2, EventTrigger.CHAT, DirectorHistory().after(scene, false, setOf(DrawnStroke(scene.steps.last().effect, 0))))!!
        val recalled = CloudStoryboard.compile(layered("ENDING:RECALL:REPLY:READING"), history)
            .proposal!!.scene!!.steps.last().layers.single().trace!!
        assertEquals(layers.last().trace!!.points, recalled.points)
        assertNull(recalled.origin)
        val reversedCarriers = wire.replace("PLAY:PAUSE:ORIGINAL", "PLAY:AVATAR_FREEZE:ORIGINAL")
            .replace("PLAY:AVATAR_FREEZE:STARE", "PLAY:PAUSE:STARE")
        assertEquals(StoryboardStatus.REPEATED_ORDER, CloudStoryboard.compile(reversedCarriers.dropLast(1) +
            ""","layers":"$opening;$middle;$ending"}""", history).status)
        assertNull(compile(opening, ending))
        assertNull(compile(middle, opening))
        assertNull(compile(opening, middle.replace("MORPH:OPENING", "MORPH:MIDDLE")))
        assertNull(compile(opening, middle.replace("REPLY", "INPUT")))
        assertNull(compile(opening, middle.replace("0X8P4X3P10X8", "0X2P4X2P10X2")))
        assertNull(compile(opening, middle.substringBeforeLast('P')))
        assertNull(compile(opening, opening.replace("TITLE", "FIELD"), middle))
        assertNull(compile(opening.replace(":WRITE", ":BLINK")))
        assertNotNull(compile(opening.replace(":WRITE", ":ERASE")))
        assertEquals(StrokePlayback.STILL, compile(opening.removeSuffix(":WRITE"))!!.scene!!.steps.first().layers.single().trace!!.playback)
    }

    @Test fun directorCanPlaceLocalDefectsWithinOneSurface() {
        fun compile(commands: String, context: DirectorContext = director) =
            CloudStoryboard.compile(withExtra(""""layers":"$commands""""), context).proposal
        val opening = "OPENING:WEAVE:AVATAR:AVATAR:READING:0:100:1:15X30X85X55"
        val ending = "ENDING:MIRROR:REPLY:REPLY:DRAFTING:0:100:1:10X5X90X25"
        val proposal = requireNotNull(compile("$opening;$ending"))
        val wire = program("PLAY:PAUSE:ORIGINAL:500;PLAY:AVATAR_FREEZE:STARE:500")
        val cloudProgram = CloudStoryboard.compile(wire.dropLast(1) + ""","layers":"$opening;$ending"}""", director)
        assertEquals(StoryboardStatus.ACCEPTED, cloudProgram.status)
        val steps = ScenePerformance.parse("PLAY 1:500 2:300")!!.stage(proposal, director)!!.scene!!.steps
        assertEquals(LayerRegion(15, 30, 85, 55), steps.first().layers.single().region)
        assertEquals(LayerRegion(10, 5, 90, 25), steps.last().layers.single().region)
        for (op in listOf("SLICE", "GHOST", "DIM")) assertNotNull(compile(ending.replace("MIRROR", op)))
        for (bad in listOf("0X0X100X100", "80X30X15X55", "-1X30X85X55", "15X30X85X34", "0X0X10X101",
            "0X0X10", "0X0XX10", "0X0X10X10X40", "0X0X10X2147483647"))
            assertNull(bad, compile(opening.substringBeforeLast(':') + ":" + bad))
        assertNull(compile(opening.substringBeforeLast(':')))
        assertNull(compile(opening.replace("AVATAR", "INPUT")))
        assertNull(compile(opening.replace("WEAVE:AVATAR:AVATAR", "CURSOR:TITLE:REPLY")))
        assertNull(compile(opening, director.copy(effects = director.effects - SceneEffect.AVATAR_CLOSE_UP)))
        assertNull(compile(ending, director.copy(effects = director.effects - SceneEffect.ATMOSPHERE)))
    }

    @Test fun sandboxCompilesParallelTracksAndRejectsUnplayableCuts() {
        fun compile(code: String, context: DirectorContext = director) =
            CloudStoryboard.compile(withExtra("\"layers\":\"" + code + "\""), context).proposal
        val first = "OPENING:GHOST:TITLE:TITLE:READING:0:100:2"
        val cursor = "OPENING:CURSOR:AVATAR:INPUT:DRAFTING:25:100:1"
        val end = "ENDING:SLICE:REPLY:REPLY:ALWAYS:0:100:1"
        val proposal = requireNotNull(compile("$first;$cursor;$end"))
        val steps = proposal.scene!!.steps
        assertEquals(2, steps.first().layers.size)
        val cue = steps.first().layers.first()
        assertTrue(cue.enabled(false))
        assertFalse(cue.enabled(true))
        assertNull(cue.phase(1f))
        assertNull(cue.phase(0f))
        assertEquals(.5f, cue.phase(.75f)!!, .001f)
        assertNull(ScenePerformance.parse("PLAY 1:300 2:300")!!.stage(proposal, director))
        assertEquals(steps.first().layers, ScenePerformance.parse("PLAY 1:500 2:300")!!.stage(proposal, director)!!.scene!!.steps.first().layers)
        val solo = ScenePerformance.parse("PLAY 1:500 2:300 SOLO")!!.stage(proposal, director)!!.scene!!
        assertEquals(listOf(cue), solo.steps.first().layers)
        assertEquals(steps.last().layers, solo.steps.last().layers)
        assertNull(compile(cursor, director.copy(effects = director.effects - SceneEffect.TEXT_GLITCH)))
        assertNull(compile(cursor, director.copy(effects = director.effects - SceneEffect.AVATAR_CLOSE_UP)))
        assertNull(compile(first, director.copy(effects = director.effects - SceneEffect.ATMOSPHERE)))
        for (bad in listOf("$first;$cursor;$first", first.replace("GHOST","EXEC"), first.replace("TITLE","INPUT"),
            first.replace("OPENING","MIDDLE"), first.replace("READING","NETWORK"), first.replace("100:2","20:2"),
            first.replace("100:2","100:3"), first.replace("100:2","101:1"), cursor.replace("INPUT","AVATAR")))
            assertNull(bad, compile(bad))
    }

    @Test fun everyEnabledEffectCanBeAuthoredInTheSandboxAndRecovers() {
        val ctx = SceneRules.context(prefs.copy(sound = true), 2, EventTrigger.CHAT)!!
        fun beat(effect: SceneEffect, face: String = "ORIGINAL") =
            "PLAY:${effect.name}:$face:${if (effect == SceneEffect.AVATAR_CLOSE_UP) 200 else 500}"
        for (effect in SceneEffect.entries) {
            val parts = when (effect) {
                SceneEffect.DOT_ARRIVAL -> listOf(beat(SceneEffect.STRAY_TYPING), beat(effect))
                SceneEffect.PORTRAIT_LAG -> listOf(beat(effect), beat(SceneEffect.AVATAR_FREEZE, "STARE"))
                SceneEffect.PAUSE -> listOf(beat(effect), beat(SceneEffect.AVATAR_FREEZE))
                else -> listOf(beat(effect), beat(SceneEffect.PAUSE))
            }
            val wire = program(parts.joinToString(";"))
            val proposal = CloudStoryboard.compile(wire, ctx).proposal
            if (!effect.enabled) { assertNull(effect.name, proposal); continue }
            val scene = requireNotNull(proposal) { effect.name }.scene!!
            val index = scene.steps.indexOfFirst { it.effect == effect }
            val timeline = SceneTimeline.prepare(scene, proposal.durationMs, proposal.intensity)!!
            assertEquals(effect, timeline.at(scene.steps.take(index).sumOf { it.durationMs } + 5).effect)
            assertEquals(EffectPhase.RECOVER, timeline.at(proposal.durationMs - 1).phase)
            assertNull(CloudStoryboard.compile(wire, ctx.copy(effects = ctx.effects - effect.capability)).proposal)
        }
    }

    private fun program(code: String) = """{"style":"ECHO","delivery":"DEADPAN","program":"$code"}"""

    @Test fun programsCanLayerSoundAndNarrowHostActionsOnlyWithinTheirGates() {
        val ctx = SceneRules.context(prefs.copy(sound = true, outlets = SceneOutlet.entries.toSet()), 2, EventTrigger.CHAT)!!
        val start = "PLAY:PAUSE:ORIGINAL:480"
        val end = "PLAY:AVATAR_FREEZE:STARE:360"
        val code = "$start;WITH:STATIC_CUT;$end;HOST:NOTICE;HOST:ICON"
        val proposal = CloudStoryboard.compile(program(code), ctx).proposal!!
        assertEquals(SceneEffect.STATIC_CUT, proposal.scene!!.steps.first().sound)
        assertEquals(setOf(SceneOutlet.NOTICE, SceneOutlet.ICON), proposal.scene.outlets)
        assertNull(CloudStoryboard.compile(program(code), ctx.copy(outlets = setOf(SceneOutlet.NOTICE))).proposal)
        assertNull(CloudStoryboard.compile(program(code), ctx.copy(effects = ctx.effects - SceneEffect.STATIC_CUT)).proposal)
        for (bad in listOf("$start;HOST:FACE;$end", "$start;$end;HOST:CAMERA", "$code;HOST:NOTICE",
            "$start;WITH:TEXT_GLITCH;$end", "$start;WITH:STATIC_CUT;$end;WITH:STATIC_CUT",
            "$start;PLAY:AVATAR_CLOSE_UP:STARE:500", "$start;PLAY:DOT_ARRIVAL:ORIGINAL:500",
            "$start;$end;EXEC:SCRIPT")) assertNull(bad, CloudStoryboard.compile(program(bad), ctx).proposal)
        assertNull(CloudStoryboard.compile(program("$start;$end").dropLast(1) + ""","pace":"EVEN"}""", ctx).proposal)
    }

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

    private val crack = "OPENING:TRACE:FIELD:FIELD:ALWAYS:0:100:1:10X15X60X45:5X0X-8X110X42X60:ASH:0X8P3X2P10X7"
    private fun layered(layers: String, score: String = "PLAY:PAUSE:ORIGINAL:500;PLAY:AVATAR_FREEZE:STARE:500") =
        program(score).dropLast(1) + ""","layers":"$layers"}"""

    @Test fun repeatedArtworkUsesVisibleShapeTargetAndMotion() {
        val draft = CloudStoryboard.compile(layered(crack), director).proposal!!
        val history = DirectorHistory().after(draft.scene!!, false)
        val next = SceneRules.context(prefs, 2, EventTrigger.CHAT, history)!!
        fun status(code: String) = CloudStoryboard.compile(code, next).status
        assertEquals(StoryboardStatus.REPEATED_ORDER, status(layered(crack.replace("ASH","ICE"))))
        assertEquals(StoryboardStatus.REPEATED_ORDER, status(layered(crack,
            "PLAY:AVATAR_FREEZE:ORIGINAL:500;PLAY:PAUSE:ORIGINAL:500")))
        for (fresh in listOf(crack.replace("FIELD","REPLY"), crack.replace("3X2","7X1"), crack.replace("X-8X","X12X")))
            assertEquals(StoryboardStatus.ACCEPTED, status(layered(fresh)))
        assertEquals(setOf("SKIP"), GlitchReview.options(draft, next).keys)
        val softer = GlitchReview.options(draft, director)["SOFTEN"]!!
        assertTrue(softer.scene!!.steps.first().layers.single().pose!!.opacity < 42)
    }

    @Test fun completedStrokeCanReturnInAnotherSceneUntilInterruptedOrExpired() {
        val scene = CloudStoryboard.compile(layered(crack), director).proposal!!.scene!!
        val plain = CloudStoryboard.compile(json, director).proposal!!.scene!!
        val unseen = DirectorHistory().after(scene, false)
        assertNull(SceneRules.context(prefs, 2, EventTrigger.CHAT, unseen)!!.reusableTrace())
        val history = DirectorHistory().after(scene, false, setOf(DrawnStroke(scene.steps.first().effect, 0))).after(plain, false)
        fun context(h: DirectorHistory) = SceneRules.context(prefs, 2, EventTrigger.CHAT, h)!!
        val next = context(history)
        assertTrue(next.toWire().contains("traceFrom"))
        assertFalse(next.toWire().contains("0X8"))
        val recall = layered("ENDING:RECALL:AVATAR:DRAFTING")
        val restored = CloudStoryboard.compile(recall, next).proposal!!.scene!!.steps.last().layers.single()
        assertEquals(scene.steps.first().layers.single().copy(from = LayerTarget.AVATAR, to = LayerTarget.AVATAR,
            condition = LayerWhen.DRAFTING), restored)
        for (blocked in listOf(director, context(history.after(plain, true)), context(history.after(plain,false).after(plain,false)),
            next.copy(effects = next.effects - SceneEffect.AVATAR_CLOSE_UP)))
            assertNull(CloudStoryboard.compile(recall, blocked).proposal)
        assertNull(CloudStoryboard.compile(recall.replace("AVATAR:DRAFTING","INPUT:DRAFTING"), next).proposal)
    }

    @Test fun authoredVisualsGetTheEntireFinalTextBeat() {
        val wire = layered(crack.replace("OPENING","ENDING"), "PLAY:PAUSE:ORIGINAL:500;PLAY:TEXT_GLITCH:STARE:500")
        val p = CloudStoryboard.compile(wire, director).proposal!!
        val timeline = SceneTimeline.prepare(p.scene!!, p.durationMs, p.intensity)!!
        for (t in listOf(840L, 940L, 999L)) {
            val frame = timeline.at(t)
            assertEquals(SceneEffect.TEXT_GLITCH, frame.effect)
            assertFalse(frame.faceOnly)
        }
        assertTrue(timeline.at(1000L).faceOnly)
        assertNull(timeline.at(p.durationMs).effect)
    }

    @Test fun correctionRevalidatesOnceAndStopsAfterWithdrawal() = kotlinx.coroutines.test.runTest {
        val good = layered(crack)
        val bad = good.replace("10X15X60X45","10X15X103X45")
        var calls = 0
        suspend fun run(input: String, replacement: String, current: () -> Boolean = { true }) =
            CloudStoryboard.compileWithCorrection(input, director, current) { hint ->
                calls++
                assertTrue(hint.contains("rectangle"))
                replacement
            }
        assertNotNull(run(bad,good).proposal)
        assertEquals(1,calls)
        val repaired = DirectorDraftTrial()
        CloudStoryboard.compileWithCorrection(bad, director, { true }, repaired) { good }
        assertEquals(StoryboardStatus.INVALID_CHOICE, repaired.first)
        assertTrue(repaired.correctionStarted)
        assertEquals(StoryboardStatus.ACCEPTED, repaired.corrected)
        val clean = DirectorDraftTrial()
        CloudStoryboard.compileWithCorrection(good, director, { true }, clean) { error("Unexpected correction") }
        assertEquals(StoryboardStatus.ACCEPTED, clean.first)
        assertFalse(clean.correctionStarted)
        assertNull(clean.corrected)
        assertNull(run(bad,bad).proposal)
        assertEquals(2,calls)
        assertNotNull(run(good,bad).proposal)
        assertNull(run(bad,good) { false }.proposal)
        assertEquals(2,calls)
        var allowed = true
        assertNull(CloudStoryboard.compileWithCorrection(bad,director,{ allowed }) { allowed = false; good }.proposal)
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
        for ((wire, status) in cases) {
            val result = CloudStoryboard.compile(wire, mild)
            assertEquals(status, result.status)
            assertNull(result.proposal)
            assertFalse(result.correction.orEmpty().contains("RUN_COMMAND"))
        }
    }

    @Test fun trailingSemicolonAndEmptyOptionalFieldsCompileCleanly() {
        val wire = """{"style":"ECHO","delivery":"HESITANT","program":"PLAY:PAUSE:ORIGINAL:400; PLAY:AVATAR_FREEZE:STARE:500;","motion":"","layers":"","route":"","motif":""}"""
        val compiled = CloudStoryboard.compile(wire, director)
        assertEquals(StoryboardStatus.ACCEPTED, compiled.status)
        assertNotNull(compiled.proposal)
        assertEquals(listOf(SceneEffect.PAUSE, SceneEffect.AVATAR_FREEZE), compiled.proposal!!.scene!!.steps.map { it.effect })
    }

    @Test fun invalidOptionalTracksReturnStaticAllowlistedCorrectionHints() {
        val base = """{"style":"ECHO","delivery":"HESITANT","program":"PLAY:PAUSE:ORIGINAL:500; PLAY:AVATAR_FREEZE:STARE:500""""
        val badGlyph = CloudStoryboard.compile("""$base,"glyph":"DOT","origin":"OPENING__REPLY","arrival":"MIDDLE__AVATAR"}""", director)
        assertEquals(StoryboardStatus.INVALID_CHOICE, badGlyph.status)
        assertTrue(badGlyph.correction.orEmpty().contains("OPENING, ENDING"))
        assertFalse(badGlyph.correction.orEmpty().contains("MIDDLE"))

        val badLayerSlot = CloudStoryboard.compile("""$base,"layers":"MIDDLE:GHOST:TITLE:TITLE:ALWAYS:0:100:1"}""", director)
        assertEquals(StoryboardStatus.INVALID_CHOICE, badLayerSlot.status)
        assertTrue(badLayerSlot.correction.orEmpty().contains("OPENING, ENDING"))

        val routeAndGlyph = CloudStoryboard.compile(
            """$base,"route":"DOT__LINE__ALWAYS__NONE__TITLE__REPLY__TITLE","glyph":"DOT","origin":"OPENING__REPLY","arrival":"ENDING__AVATAR"}""",
            director,
        )
        assertEquals(StoryboardStatus.INVALID_TIMELINE, routeAndGlyph.status)
        assertTrue(routeAndGlyph.correction.orEmpty().contains("Do not combine route"))
    }
}
