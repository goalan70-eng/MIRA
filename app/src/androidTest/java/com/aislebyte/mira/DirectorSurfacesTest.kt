package com.aislebyte.mira

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.Color
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.roundToInt
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.aislebyte.core.*
import com.aislebyte.mira.horror.HorrorVisualPolicy
import com.aislebyte.mira.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DirectorSurfacesTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun authoredStrokeIsDrawnReshapedErasedAndClearedOnItsOwnSurface() {
        val context = SceneRules.context(DirectorPreferences(enabled = true, atmosphere = true,
            closeUp = true, reducedMotion = false), 2, EventTrigger.CHAT)!!
        val program = "PLAY:PAUSE:ORIGINAL:500;PLAY:TEXT_DISTORT:SMILE:500;PLAY:AVATAR_FREEZE:STARE:500"
        val rect = "10X10X70X50"
        val brush = "0X0X0X100X50X50:ICE"
        val strokes = listOf("OPENING:TRACE:TITLE:TITLE:ALWAYS:0:100:1:$rect:$brush:0X2P5X2P10X2:WRITE",
            "MIDDLE:MORPH:OPENING:REPLY:$rect:0X8P5X8P10X8",
            "ENDING:TRACE:REPLY:REPLY:ALWAYS:0:100:1:$rect:$brush:0X8P5X8P10X8:ERASE")
        val wire = """{"style":"ECHO","delivery":"DEADPAN","program":"$program","layers":"${strokes.joinToString(";")}"}"""
        val plan = requireNotNull(CloudStoryboard.compile(wire, context).proposal?.scene)
        val duration = SceneRules.playbackDuration(plan)
        val timeline = requireNotNull(SceneTimeline.prepare(plan, duration, 2))
        val elapsed = mutableLongStateOf(0)
        compose.setContent {
            val moment = timeline.at(elapsed.longValue)
            val layers = plan.steps.find { it.effect == moment.effect }?.layers.orEmpty()
            Column {
                for (surface in listOf(LayerTarget.TITLE, LayerTarget.REPLY)) {
                    Box(Modifier.size(120.dp, 80.dp).testTag(surface.name).background(Color.Black)
                        .sceneLayers(surface, layers, moment.progress))
                }
            }
        }
        fun litRows(ms: Long, surface: LayerTarget): List<Int> {
            compose.runOnIdle { elapsed.longValue = ms }
            val image = compose.onNodeWithTag(surface.name).captureToImage().asAndroidBitmap()
                .copy(Bitmap.Config.ARGB_8888, false)
            return try {
                buildList {
                    for (y in 0 until image.height) for (x in 0 until image.width)
                        if (android.graphics.Color.blue(image.getPixel(x, y)) > 8) add(y)
                }
            } finally { image.recycle() }
        }
        val early = litRows(125, LayerTarget.TITLE)
        assertTrue(early.isNotEmpty())
        assertTrue(litRows(375, LayerTarget.TITLE).size > 2 * early.size)
        assertTrue(litRows(375, LayerTarget.REPLY).isEmpty())
        val start = litRows(625, LayerTarget.REPLY)
        val end = litRows(875, LayerTarget.REPLY)
        assertTrue(start.isNotEmpty() && end.isNotEmpty())
        assertTrue(end.average() > start.average() + 4)
        assertTrue(litRows(875, LayerTarget.TITLE).isEmpty())
        val erased = litRows(1375, LayerTarget.REPLY)
        assertTrue(erased.isNotEmpty() && litRows(1125, LayerTarget.REPLY).size > 2 * erased.size)
        for (surface in listOf(LayerTarget.TITLE, LayerTarget.REPLY)) {
            assertTrue(litRows(duration, surface).isEmpty())
        }
    }

    @Test fun offlineGlitchesChangePixelsAndRecoverWithoutEditingTheDraft() {
        val data = StoredData(stage = Stage.OBSESSION, consent = Consent(horror = true), intensity = 1)
        val turn = mutableLongStateOf(1)
        val random = kotlin.random.Random(42)
        val available = androidx.compose.runtime.mutableStateOf(false)
        val mode = androidx.compose.runtime.mutableStateOf(Stage.ASSISTANT)
        val draft = androidx.compose.runtime.mutableStateOf("내 초안")
        compose.setContent {
            val state = ChatState(data = data.copy(stage = mode.value, nextTurn = turn.longValue), loaded = true)
            val glitch = rememberAmbientGlitch(state, available.value, random = random)
            val avatar = AvatarPresentation(Emotion.CALM, AvatarState.IDLE, false, false, false)
            Column(Modifier.fillMaxWidth().background(Color.White).testTag("chat_fixture")) {
                ChatHeader(state, avatar, com.aislebyte.mira.horror.HorrorVisualFrame(), Availability.UNAVAILABLE,
                    MiraCopy(true), Color.Black, {}, "MIRA", {}, {}, {}, glitch)
                ChatComposer(draft.value, { draft.value = it }, state, MiraCopy(true), {}, {}, {},
                    echo = glitch == SceneEffect.COMPOSER_ECHO)
            }
        }
        compose.mainClock.autoAdvance = false
        fun tick(ms: Long) { compose.mainClock.advanceTimeBy(ms); compose.waitForIdle() }
        val tags = listOf("glitch_header_shift", "glitch_title_roll", "glitch_divider_slip", "glitch_composer_echo")
        fun tag(name: String) = compose.onNodeWithTag(name, useUnmergedTree = true)
        fun picture() = tag("chat_fixture").captureToImage().asAndroidBitmap()
        compose.runOnIdle { available.value = true }
        tick(550)
        tags.forEach { tag(it).assertDoesNotExist() }
        compose.runOnIdle { available.value = false; mode.value = Stage.OBSESSION }
        tick(550)
        tags.forEach { tag(it).assertDoesNotExist() }
        val baseline = picture()
        compose.runOnIdle { available.value = true }
        var previous: String? = null
        val gaps = mutableSetOf<Int>()
        repeat(5) { index ->
            var gap = 0
            var visible: List<String>
            do {
                if (index > 0) {
                    compose.runOnIdle { turn.longValue += 1 }
                    gap++
                }
                tick(550)
                visible = tags.filter { compose.onAllNodesWithTag(it, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            } while (visible.isEmpty() && index > 0 && gap < 7)
            val name = visible.single()
            if (index > 0) {
                assertTrue(gap in 3..7)
                gaps += gap
            }
            assertNotEquals(previous, name)
            previous = name
            val distorted = picture()
            assertFalse("Expected visible pixels to change for $name", baseline.sameAs(distorted))
            distorted.recycle()
            tick(1000)
            tag(name).assertDoesNotExist()
            val restored = picture()
            assertTrue("Expected pixels to recover for $name", baseline.sameAs(restored))
            restored.recycle()
            tag("chat_input").assertTextContains("내 초안")
        }
        assertTrue("The ambient interval should vary", gaps.size > 1)
        baseline.recycle()
        compose.runOnIdle { turn.longValue += 7 }
        tick(550)
        assertTrue(tags.any { compose.onAllNodesWithTag(it, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() })
        compose.runOnIdle { mode.value = Stage.ASSISTANT }
        tick(32)
        tags.forEach { tag(it).assertDoesNotExist() }
    }

    @Test fun reviewedTypingMovesOneDotAndRecoversWithDraftIntact() {
        val prefs = DirectorPreferences(true,true,true,true,false)
        val dc = SceneRules.context(prefs,2,EventTrigger.CHAT)!!
        val draft = CloudStoryboard.compile("""{"style":"ECHO","pace":"EVEN","delivery":"DEADPAN","opening":"PAUSE__ORIGINAL","ending":"TEXT_GLITCH__SMILE"}""",dc).proposal!!
        val reviewed = GlitchReview.options(draft,dc).getValue("BORROWED_DOT_FIRST")!!
        val message = Message("reply",1,Role.MIRA,"A quiet afternoon.",Provider.ON_DEVICE)
        val data = StoredData(stage=Stage.OBSESSION,consent=Consent(horror=true,cloudStory=true),intensity=2,
            messages=listOf(message),nextEventSequence=2)
        val state = ChatState(data=data,loaded=true,directorPreferences=prefs,effect=ActiveEffect(
            EventEnvelope("review",reviewed,data.revision,1,StorySource.CLOUD,director=dc),message.id))
        val time = mutableLongStateOf(0)
        val input = androidx.compose.runtime.mutableStateOf("")
        compose.setContent {
            val moment = SceneTimeline.at(reviewed.scene!!,reviewed.durationMs,time.longValue,reviewed.intensity)
            val frame = HorrorVisualPolicy.frame(state,moment.phase,sceneEffect=moment.effect,faceOnly=moment.faceOnly)
            Column {
                ChatMessage(message,state,frame,MiraCopy(false),false,false,false,null,{},null,{})
                androidx.compose.foundation.text.BasicTextField(input.value,{ input.value=it },Modifier.testTag("draft"))
            }
        }
        fun tag(name: String) = compose.onNodeWithTag(name,useUnmergedTree=true)
        tag("draft").performClick().performTextInput("unsent")
        tag("director_stray_typing").assertIsDisplayed()
        tag("director_mark_reply").assertDoesNotExist()
        compose.runOnIdle { time.longValue = reviewed.scene!!.steps.first().durationMs }
        tag("director_stray_typing").assertIsDisplayed()
        tag("director_mark_reply").assertIsDisplayed()
        compose.runOnIdle { time.longValue = reviewed.durationMs }
        tag("director_stray_typing").assertDoesNotExist()
        tag("director_mark_reply").assertDoesNotExist()
        tag("message_MIRA").assertTextEquals(message.text)
        tag("draft").assertIsFocused().assertTextEquals("unsent")
        assertEquals(listOf(message),state.data.messages)
    }

    @Test fun fourBeatsChangeDifferentSurfacesAndRecover() {
        val prefs = DirectorPreferences(true, true, true, true, false)
        val context = SceneRules.context(prefs, 2, EventTrigger.CHAT)!!
        val wire = """{"style":"ECHO","pace":"EVEN","delivery":"DEADPAN","opening":"REPLY_VOID__ORIGINAL","middle":"STRAY_TYPING__ORIGINAL","accent":"PORTRAIT_ABSENCE__ORIGINAL","ending":"EDGE_SHADOW__ORIGINAL"}"""
        val proposal = CloudStoryboard.compile(wire, context).proposal!!
        val message = Message("reply",1,Role.MIRA,"The room is quiet.",Provider.ON_DEVICE)
        val data = StoredData(stage=Stage.OBSESSION,consent=Consent(horror=true),intensity=2,
            messages=listOf(message),nextEventSequence=2)
        val active = ChatState(data=data,loaded=true,directorPreferences=prefs,effect=ActiveEffect(
            EventEnvelope("sample",proposal,data.revision,1,StorySource.CLOUD,director=context),message.id))
        val time = mutableLongStateOf(proposal.durationMs)
        val t = MiraCopy(false)
        compose.setContent {
            val moment = SceneTimeline.at(proposal.scene!!,proposal.durationMs,time.longValue,2)
            val frame = HorrorVisualPolicy.frame(active,moment.phase,atmosphere=true,sceneEffect=moment.effect,faceOnly=moment.faceOnly)
            val avatar = AvatarPresentation(Emotion.CALM,AvatarState.IDLE,false,false,false)
            Column(Modifier.fillMaxWidth().background(Color.White)) {
                ChatHeader(active,avatar,frame,Availability.UNAVAILABLE,t,Color.Black,{},"MIRA",{},{},{})
                ChatMessage(message,active,frame,t,false,false,false,null,{},null,{})
                Box(Modifier.size(150.dp).background(Color.White).testTag("viewport")) {
                    HorrorAtmosphere(frame)
                }
            }
        }
        fun tag(name:String) = compose.onNodeWithTag(name, useUnmergedTree=true)
        fun at(ms:Long) { compose.runOnIdle { time.longValue=ms }; compose.waitForIdle() }
        compose.waitUntil(15_000) { compose.activity.hasWindowFocus() }
        fun pixels(name: String): Bitmap {
            val bounds = tag(name).fetchSemanticsNode().boundsInWindow
            val offset = compose.runOnIdle {
                val screen = IntArray(2)
                val window = IntArray(2)
                compose.activity.window.decorView.apply {
                    getLocationOnScreen(screen)
                    getLocationInWindow(window)
                }
                (screen[0] - window[0]) to (screen[1] - window[1])
            }
            val screen = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            return try {
                Bitmap.createBitmap(screen, offset.first + bounds.left.roundToInt(), offset.second + bounds.top.roundToInt(),
                    bounds.width.roundToInt(), bounds.height.roundToInt())
            } finally { screen.recycle() }
        }
        fun colors(name: String): Set<Int> {
            val bitmap = pixels(name)
            return try {
                // Sample the lettering, away from the rounded corners of the reply surface.
                val x = bitmap.width / 4
                val y = bitmap.height / 4
                val width = bitmap.width - 2 * x
                val height = bitmap.height - 2 * y
                val rgb = IntArray(width * height)
                bitmap.getPixels(rgb, 0, width, x, y, width, height)
                rgb.toSet()
            } finally { bitmap.recycle() }
        }
        compose.waitUntil(5000) { colors("message_MIRA").size > 1 }
        val normal=colors("message_MIRA")
        assertTrue(normal.size>1)
        at(0)
        tag("message_MIRA").assertTextEquals(message.text)
        compose.waitUntil(5000) { colors("message_MIRA").size == 1 }
        at(500)
        compose.waitUntil(5000) { colors("message_MIRA") == normal }
        tag("director_stray_typing").assertIsDisplayed()
        at(1000)
        tag("director_stray_typing").assertDoesNotExist()
        tag("director_empty_portrait").assertIsDisplayed()
        tag("mira_avatar").assertIsDisplayed()
        at(1500)
        tag("director_empty_portrait").assertDoesNotExist()
        tag("mira_avatar").assertIsDisplayed()
        tag("horror_atmosphere").assertIsDisplayed()
        compose.waitUntil(6000) {
            val shadow = pixels("viewport")
            try {
                android.graphics.Color.red(shadow.getPixel(shadow.width / 16, shadow.height / 16)) + 30 <
                    android.graphics.Color.red(shadow.getPixel(shadow.width / 2, shadow.height / 2))
            } finally { shadow.recycle() }
        }
        at(proposal.durationMs)
        tag("horror_atmosphere").assertDoesNotExist()
        compose.waitUntil(5000) { colors("viewport") == setOf(android.graphics.Color.WHITE) }
        compose.waitUntil(5000) { colors("message_MIRA") == normal }
        assertEquals(listOf(message),active.data.messages)
    }
}
