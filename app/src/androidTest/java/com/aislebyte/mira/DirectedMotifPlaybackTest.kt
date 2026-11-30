package com.aislebyte.mira

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.test.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.aislebyte.mira.ui.LayerCursors
import com.aislebyte.mira.ui.LocalSceneAnchors
import com.aislebyte.mira.ui.SceneAnchors
import com.aislebyte.mira.ui.sceneAnchor
import com.aislebyte.mira.ui.sceneLayers
import com.aislebyte.mira.ui.SignalLossShade
import com.aislebyte.mira.horror.HorrorVisualFrame
import com.aislebyte.mira.horror.ScreenArtifact
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.aislebyte.core.*
import com.aislebyte.mira.horror.HorrorVisualPolicy
import com.aislebyte.mira.ui.HorrorAtmosphere
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Synthetic director response; render its asymmetric pixel motif in the production Compose canvas. */
class DirectedMotifPlaybackTest {
    @get:Rule val ui = createComposeRule()

    @Test fun sandboxDrawsReversibleLayersAndCursorAllowsTouchThrough() {
        val anchors = SceneAnchors()
        val cue = mutableStateOf(LayerCue(LayerOp.GHOST, LayerTarget.TITLE, LayerTarget.TITLE, LayerWhen.ALWAYS, 0, 100, 1))
        val time = mutableStateOf(0f)
        var clicks = 0
        ui.setContent {
            val layers = listOf(cue.value)
            CompositionLocalProvider(LocalSceneAnchors provides anchors) {
                Box(Modifier.size(120.dp).background(Color.Black).testTag("screen").clickable { clicks++ }) {
                    Box(Modifier.offset(10.dp, 10.dp).size(40.dp).sceneAnchor(LayerTarget.TITLE)
                        .sceneLayers(LayerTarget.TITLE, layers, time.value).drawBehind {
                            drawRect(Color.Black)
                            drawRect(Color.White, Offset(size.width * .5f, 0f), Size(size.width * .5f, size.height))
                        })
                    Box(Modifier.offset(80.dp, 80.dp).size(20.dp).sceneAnchor(LayerTarget.AVATAR))
                    LayerCursors(anchors, layers, time.value, Color.White, Modifier.fillMaxSize())
                }
            }
        }
        val screen = ui.onNodeWithTag("screen")
        fun light(x: Int, y: Int): Float {
            val pixels = screen.captureToImage().toPixelMap()
            return pixels[x * pixels.width / 120, y * pixels.height / 120].red
        }
        for ((op, point) in listOf(LayerOp.GHOST to (28 to 21), LayerOp.SLICE to (31 to 34), LayerOp.DIM to (40 to 35))) {
            ui.runOnIdle { cue.value = cue.value.copy(op = op); time.value = 0f }
            val base = light(point.first, point.second)
            ui.runOnIdle { time.value = .5f }
            // The slice slides a copy to the right; opaque dark pixels extend into the white stripe.
            assertTrue(op.name, kotlin.math.abs(light(point.first, point.second) - base) > .05f)
            ui.runOnIdle { time.value = 1f }
            assertEquals(base, light(point.first, point.second), .01f)
        }
        ui.runOnIdle {
            cue.value = cue.value.copy(op = LayerOp.CURSOR, to = LayerTarget.AVATAR)
            time.value = .5f
        }
        assertTrue(light(60, 62) > .3f)
        screen.performTouchInput { click(center) }
        assertEquals(1, clicks)
        ui.runOnIdle { time.value = 1f }
        assertEquals(0f, light(60, 62), .01f)
    }

    @Test fun authoredStrokeAndTransformedCopyRenderAtTheirPeakAndRecover() {
        val spec = mutableStateOf("OPENING:TRACE:FIELD:FIELD:ALWAYS:0:100:1:10X20X70X60:0X0X0X100X55X65:ICE:0X5P5X5P5X9")
        val prefs = DirectorPreferences(enabled = true, atmosphere = true, reducedMotion = false)
        val director = SceneRules.context(prefs, 2, EventTrigger.CHAT)!!
        val phase = mutableStateOf(.65f)
        ui.setContent {
            val code = """{"style":"ECHO","delivery":"DEADPAN","program":"PLAY:PAUSE:ORIGINAL:500;PLAY:AVATAR_FREEZE:ORIGINAL:500","layers":"${spec.value}"}"""
            val cue = requireNotNull(CloudStoryboard.compile(code, director).proposal).scene!!.steps.first().layers.single()
            Box(Modifier.size(100.dp).testTag("artwork").sceneLayers(cue.from, listOf(cue), phase.value)
                .drawBehind {
                    drawRect(Color.Black)
                    drawRect(Color.White, Offset(size.width * .5f, 0f), Size(size.width * .5f, size.height))
                })
        }
        fun sample(x: Int, y: Int): Color {
            val p = ui.onNodeWithTag("artwork").captureToImage().toPixelMap()
            return p[x * p.width / 100, y * p.height / 100]
        }
        assertTrue(sample(30,40).blue > .19f)
        assertTrue(sample(30,32).blue < .02f)
        ui.runOnIdle { phase.value = 1f }
        assertTrue(sample(30,40).blue < .02f)
        ui.runOnIdle {
            spec.value = "OPENING:WARP:REPLY:REPLY:ALWAYS:0:100:1:20X20X80X60:20X0X0X100X55X65"
            phase.value = .65f
        }
        assertTrue(sample(56,40).red in .3f.. .7f)
        assertTrue(sample(56,70).red > .98f)
        ui.runOnIdle { phase.value = 1f }
        assertTrue(sample(56,40).red > .98f)
    }

    @Test fun regionalLayersChangeOnlyAuthoredPixelsAndRecover() {
        val op = mutableStateOf(LayerOp.MIRROR)
        val time = mutableStateOf(.5f)
        ui.setContent {
            val cue = LayerCue(op.value, LayerTarget.REPLY, LayerTarget.REPLY, LayerWhen.ALWAYS,
                0, 100, 1, LayerRegion(20, 20, 80, 60))
            Box(Modifier.size(100.dp).testTag("patch").sceneLayers(LayerTarget.REPLY, listOf(cue), time.value)
                .drawBehind {
                    drawRect(Color.Black)
                    drawRect(Color.White, Offset(size.width / 2, 0f), Size(size.width / 2, size.height))
                })
        }
        fun pixels() = ui.onNodeWithTag("patch").captureToImage().toPixelMap()
        for (effect in listOf(LayerOp.MIRROR, LayerOp.WEAVE, LayerOp.DIM)) {
            ui.runOnIdle { op.value = effect; time.value = .5f }
            val active = pixels()
            fun red(x: Int, y: Int) = active[x * active.width / 100, y * active.height / 100].red
            when (effect) {
                LayerOp.MIRROR -> assertTrue(red(30, 30) > .2f && red(70, 30) < .8f)
                LayerOp.WEAVE -> assertTrue(red(52, 30) < .8f && red(48, 50) > .2f)
                else -> assertTrue(red(70, 30) < .95f)
            }
            ui.runOnIdle { time.value = 1f }
            val clean = pixels()
            for (y in 0 until clean.height) for (x in 0 until clean.width) {
                val expected = if (x + .5f < clean.width / 2f) 0f else 1f
                // The boundary pixel can straddle the original black/white edge.
                if (kotlin.math.abs(x + .5f - clean.width / 2f) <= 1f) continue
                assertEquals(expected, clean[x, y].red, .01f)
                if (x < clean.width * .19f || x > clean.width * .81f ||
                    y < clean.height * .19f || y > clean.height * .61f)
                    assertEquals(expected, active[x, y].red, .01f)
            }
        }
    }

    @Test fun passingMarkTurnsAndAffectsOnlyTheSurfaceItHasReached() {
        val context = SceneRules.context(DirectorPreferences(enabled = true, atmosphere = true, closeUp = true,
            reducedMotion = false), 2, EventTrigger.CHAT)!!
        val path = "DOT__LINE__ALWAYS__NONE__TITLE__AVATAR_RIGHT_DIM_EARLY__REPLY_LEFT_DIM_LATE__TITLE"
        val wire = """{"style":"ECHO","delivery":"DEADPAN","program":"PLAY:PAUSE:ORIGINAL:500;PLAY:TEXT_DISTORT:SMILE:500;PLAY:AVATAR_FREEZE:ORIGINAL:500","route":"$path"}"""
        val proposal = requireNotNull(CloudStoryboard.compile(wire, context).proposal)
        val plan = requireNotNull(proposal.scene)
        val timeline = requireNotNull(SceneTimeline.prepare(plan, proposal.durationMs, 2))
        val clock = mutableStateOf(100L)
        val anchors = SceneAnchors()
        ui.setContent {
            val moment = timeline.at(clock.value)
            val beat = plan.steps.indexOfFirst { it.effect == moment.effect }
            val leg = if (beat >= 0 && !moment.faceOnly) plan.route!!.leg(beat) else null
            CompositionLocalProvider(LocalSceneAnchors provides anchors) {
                Box(Modifier.size(120.dp).background(Color.Black).testTag("waypoints")) {
                    for ((surface, left) in listOf(LayerTarget.TITLE to 10, LayerTarget.AVATAR to 50, LayerTarget.REPLY to 90)) {
                        val center = with(ui.density) { Offset(10.dp.toPx(), 10.dp.toPx()) }
                        Box(Modifier.offset(left.dp, 40.dp).size(20.dp).sceneAnchor(surface, center)
                            .sceneLayers(surface, listOfNotNull(leg?.arrivalLayer()), moment.progress).background(Color.White))
                    }
                    LayerCursors(anchors, emptyList(), moment.progress, Color.White, Modifier.fillMaxSize(), leg)
                }
            }
        }
        fun red(ms: Long, x: Int, y: Int): Float {
            ui.runOnIdle { clock.value = ms }
            val p = ui.onNodeWithTag("waypoints").captureToImage().toPixelMap()
            return p[x * p.width / 120, y * p.height / 120].red
        }
        assertTrue(red(100, 40, 57) > .4f)
        assertTrue(red(100, 53, 44) > .98f)
        assertTrue(red(350, 53, 44) < .90f)
        assertTrue(red(350, 93, 44) > .98f)
        assertTrue(red(650, 80, 43) > .4f)
        assertTrue(red(900, 53, 44) > .98f)
        assertTrue(red(900, 93, 44) < .90f)
        assertTrue(red(proposal.durationMs, 93, 44) > .98f)
        assertTrue(red(proposal.durationMs, 80, 43) < .05f)
    }

    @Test fun curvedMarkMeetsTheNextLegAndTheLandingShadeClears() {
        val stops = listOf(LayerTarget.TITLE, LayerTarget.AVATAR, LayerTarget.REPLY)
        val route = SceneRoute(SceneGlyph.DOT, RouteBend.LEFT, LayerWhen.ALWAYS, RouteArrival.DIM, stops)
        val anchors = SceneAnchors()
        val index = mutableStateOf(0)
        val progress = mutableStateOf(.5f)
        ui.setContent {
            val leg = route.leg(index.value)
            CompositionLocalProvider(LocalSceneAnchors provides anchors) {
                Box(Modifier.size(120.dp).background(Color.Black).testTag("route_surface")) {
                    Box(Modifier.offset(10.dp,40.dp).size(20.dp).sceneAnchor(LayerTarget.TITLE))
                    Box(Modifier.offset(50.dp,40.dp).size(20.dp).sceneAnchor(LayerTarget.AVATAR))
                    val end = with(ui.density) { Offset(10.dp.toPx(),10.dp.toPx()) }
                    Box(Modifier.offset(90.dp,40.dp).size(20.dp).sceneAnchor(LayerTarget.REPLY,end)
                        .sceneLayers(LayerTarget.REPLY,listOfNotNull(leg.arrivalLayer()),progress.value).background(Color.White))
                    LayerCursors(anchors, emptyList(), progress.value, Color.White, Modifier.fillMaxSize(), leg)
                }
            }
        }
        fun red(x: Int, y: Int): Float {
            val p = ui.onNodeWithTag("route_surface").captureToImage().toPixelMap()
            return p[x*p.width/120,y*p.height/120].red
        }
        assertTrue(red(40,43) > .45f)
        assertTrue(red(40,50) < .05f)
        ui.runOnIdle { progress.value = 1f }
        val atBoundary = red(60,50)
        assertTrue(atBoundary > .45f)
        ui.runOnIdle { index.value = 1; progress.value = 0f }
        assertEquals(atBoundary, red(60,50), .02f)
        ui.runOnIdle { progress.value = .75f }
        assertTrue(red(94,55) < .90f)
        ui.runOnIdle { progress.value = 1f }
        assertTrue(red(94,55) > .98f)
    }

    @Test fun dimmingKeepsDraftFocusAndAllowsImmediateRecoveryByTouch() {
        val draft = mutableStateOf("")
        val opacity = mutableStateOf(0f)
        val frame = mutableStateOf(HorrorVisualFrame(artifact = ScreenArtifact.SCANLINES))
        ui.setContent {
            Box(Modifier.size(200.dp).background(Color.White).testTag("screen")) {
                BasicTextField(draft.value, { draft.value = it }, Modifier.testTag("draft"))
                Box(Modifier.align(Alignment.BottomEnd).size(48.dp).testTag("recover").clickable { opacity.value = 0f })
                SignalLossShade(frame.value, opacity.value, Modifier.fillMaxSize())
            }
        }
        fun brightness(): Float {
            val pixels = ui.onNodeWithTag("screen").captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 2].red
        }
        val input = ui.onNodeWithTag("draft")
        input.performClick().performTextInput("draft")
        ui.runOnIdle { opacity.value = .96f }
        assertTrue(brightness() < .1f)
        input.assertIsFocused().performTextInput(" kept")
        input.assertTextEquals("draft kept")
        ui.onNodeWithTag("recover").performTouchInput { click() }
        assertTrue(brightness() > .95f)
        ui.onNodeWithTag("signal_loss_shade").assertDoesNotExist()
        input.assertIsFocused().assertTextEquals("draft kept")
        ui.runOnIdle { frame.value = HorrorVisualFrame(); opacity.value = .96f }
        assertTrue(brightness() > .95f)
    }

    @android.annotation.SuppressLint("UseOfNonLambdaOffsetOverload")
    @Test fun conditionalStrokeBecomesRecallableOnlyAfterItsDrawPass() {
        val prefs = DirectorPreferences(enabled = true, atmosphere = true, reducedMotion = false)
        val ctx = requireNotNull(SceneRules.context(prefs, 2, EventTrigger.CHAT))
        val wire = """{"program":"PLAY:PAUSE:ORIGINAL:500;PLAY:TEXT_GLITCH:STARE:500","style":"ECHO","delivery":"DEADPAN","layers":"OPENING:TRACE:FIELD:FIELD:DRAFTING:0:100:1:10X20X70X60:0X0X0X100X55X65:ICE:0X5P10X5"}"""
        val proposal = requireNotNull(CloudStoryboard.compile(wire, ctx).proposal)
        val plan = requireNotNull(proposal.scene)
        val step = plan.steps.first()
        val event = ActiveEffect(EventEnvelope("observed", proposal, StoredData().revision, 1, StorySource.SCRIPTED_DEMO, director = ctx), null)
        val drafting = mutableStateOf(false)
        val outside = mutableStateOf(false)
        val phase = mutableStateOf(.65f)
        ui.setContent {
            CompositionLocalProvider(com.aislebyte.mira.ui.LocalDrawnStroke provides { cue -> event.markStrokeDrawn(step.effect, cue) }) {
                Box(Modifier.size(100.dp).testTag("observed").clipToBounds()) {
                    Box(Modifier.offset(if (outside.value) 110.dp else 0.dp, 0.dp).size(100.dp).sceneLayers(LayerTarget.FIELD,
                        step.layers.filter { it.enabled(drafting.value) }, phase.value).background(Color.Black))
                }
            }
        }
        fun recalled(interrupted: Boolean = false): LayerCue? {
            ui.onNodeWithTag("observed").captureToImage()
            val history = DirectorHistory().after(plan, interrupted, event.drawnStrokes())
            return SceneRules.context(prefs, 2, EventTrigger.CHAT, history)?.reusableTrace()
        }
        assertNull(recalled())
        ui.runOnIdle { phase.value = 0f; drafting.value = true }
        assertNull(recalled())
        ui.runOnIdle { phase.value = .65f; outside.value = true }
        assertNull(recalled())
        ui.runOnIdle { outside.value = false }
        assertEquals(step.layers.single(), recalled())
        assertNull(recalled(interrupted = true))
    }

    @Test fun recalledStrokeSurvivesTheFinalTextBeatAndClearsAtTheBoundary() {
        val prefs = DirectorPreferences(enabled = true, atmosphere = true, reducedMotion = false)
        fun compile(layers: String, context: DirectorContext): StoryProposal {
            val wire = """{"program":"PLAY:PAUSE:ORIGINAL:500;PLAY:TEXT_GLITCH:STARE:500","style":"ECHO","delivery":"DEADPAN","layers":"$layers"}"""
            return requireNotNull(CloudStoryboard.compile(wire, context).proposal)
        }
        val first = compile("OPENING:TRACE:FIELD:FIELD:ALWAYS:0:100:1:10X20X70X60:0X0X0X100X55X65:ICE:0X5P10X5",
            SceneRules.context(prefs, 2, EventTrigger.CHAT)!!)
        val firstPlan = requireNotNull(first.scene)
        val history = DirectorHistory().after(firstPlan, false, setOf(DrawnStroke(firstPlan.steps.first().effect, 0)))
        val context = SceneRules.context(prefs, 2, EventTrigger.CHAT, history)!!
        val next = compile("ENDING:RECALL:REPLY:ALWAYS", context)
        val message = Message("m", 1, Role.MIRA, "Synthetic reply")
        val data = StoredData(stage = Stage.OBSESSION, consent = Consent(horror = true), intensity = 2,
            messages = listOf(message), nextEventSequence = 2)
        val event = EventEnvelope("callback", next, data.revision, 1, StorySource.SCRIPTED_DEMO, director = context)
        val state = ChatState(data = data, loaded = true, effect = ActiveEffect(event,message.id), directorPreferences = prefs)
        val elapsed = mutableLongStateOf(875L)
        val timeline = SceneTimeline.prepare(next.scene!!, next.durationMs, 2)!!
        ui.setContent {
            val moment = timeline.at(elapsed.longValue)
            val frame = HorrorVisualPolicy.frame(state, moment.phase, atmosphere = true, sceneEffect = moment.effect,
                faceOnly = moment.faceOnly)
            Box(Modifier.size(100.dp).background(Color.Black).testTag("callback")
                .sceneLayers(LayerTarget.REPLY, frame.layers, moment.progress))
        }
        fun light(): Float {
            val px = ui.onNodeWithTag("callback").captureToImage().toPixelMap()
            return px[px.width * 3 / 10, px.height * 4 / 10].blue
        }
        assertTrue(light() > .13f)
        ui.runOnIdle { elapsed.longValue = 1000L }
        assertTrue(light() < .01f)
    }

    @Test fun authoredPixelsAppearWithTheBeatAndClearAtRecovery() {
        val elapsed = mutableLongStateOf(0)
        val message = Message("m", 1, Role.MIRA, "Synthetic reply", Provider.SCRIPTED_DEMO)
        val prefs = DirectorPreferences(enabled = true, atmosphere = true, reducedMotion = false)
        val data = StoredData(stage = Stage.OBSESSION, consent = Consent(horror = true), intensity = 2,
            messages = listOf(message), nextEventSequence = 2)
        val plan = ScenePlan(SceneStyle.ECHO, listOf(SceneStep(SceneEffect.PAUSE, 600, SceneFace.SMILE, backdrop = true),
            SceneStep(SceneEffect.AVATAR_FREEZE, 600, SceneFace.STARE)), SceneDelivery.BRIGHT, "X" + "O".repeat(24))
        val proposal = StoryProposal(EventType.DIRECTED_SCENE, 1500, 2, plan)
        val envelope = EventEnvelope("scene", proposal, data.revision, 1, StorySource.SCRIPTED_DEMO,
            director = SceneRules.context(prefs, 2, EventTrigger.CHAT))
        val state = ChatState(data = data, loaded = true, effect = ActiveEffect(envelope, message.id), directorPreferences = prefs)
        ui.setContent {
            val moment = SceneTimeline.at(plan, proposal.durationMs, elapsed.longValue)
            val frame = HorrorVisualPolicy.frame(state, moment.phase, atmosphere = true, sceneEffect = moment.effect)
            Box(Modifier.size(180.dp).background(Color.Black).testTag("screen")) { HorrorAtmosphere(frame) }
        }
        val cell = with(ui.density) { 6.dp.toPx() }
        fun sample(col: Int): Color {
            val pixels = ui.onNodeWithTag("screen").captureToImage().toPixelMap()
            return pixels[(pixels.width - (6.5f - col) * cell).toInt(), (2.5f * cell).toInt()]
        }
        assertNotEquals(Color.Black, sample(0))
        assertEquals(Color.Black, sample(1))
        for (time in listOf(600L, 1200L, 1500L)) {
            ui.runOnIdle { elapsed.longValue = time }
            assertEquals(Color.Black, sample(0))
        }
    }
}
