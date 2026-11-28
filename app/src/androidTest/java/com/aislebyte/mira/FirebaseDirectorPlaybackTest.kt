package com.aislebyte.mira

import android.graphics.Bitmap
import android.os.Bundle
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.File
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.ai.FirebaseAbstractStoryPlanner
import com.aislebyte.mira.rooms.*
import com.aislebyte.mira.sharing.SharedMediaInbox
import com.aislebyte.mira.ui.MiraScreen
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/** Network opt-in and an independent offline control. Both use the production validator, session and chat screen. */
class FirebaseDirectorPlaybackTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: org.junit.rules.TestRule = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val commonCues = listOf(SceneEffect.DRAFT_TAKEOVER, SceneEffect.FALSE_DISMISS, SceneEffect.STATUS_ECHO)
    private val args get() = InstrumentationRegistry.getArguments()
    private fun evidence(key: String, value: String) {
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString(key,value) })
    }
    @Test fun livePlanPlaysOnChatScreen() {
        assumeTrue(args.getString("verifyCloudDirector") == "true")
        assertTrue(BuildConfig.CLOUD_ENABLED)
        assertFalse(BuildConfig.AVATAR_CLOUD_ENABLED)
        val project = requireNotNull(args.getString("expectedProjectId"))
        assertEquals(project,FirebaseApp.getInstance().options.projectId)
        evidence("project_model","$project / ${BuildConfig.CLOUD_MODEL}")
        val full = args.getString("fullPalette") == "true"
        exercise(true, realtime = !full, cues = drawableFaults.values.toList(), full = full)
    }

    @Test fun offlineControlPlaysOnChatScreen() = exercise(false, realtime = args.getString("observeRealtime") == "true")

    @Test fun restrictedCueSlotsRecoverOnTheChatScreen() =
        exercise(false, slotDraft = true, cues = listOf(SceneEffect.BUBBLE_DRIFT, SceneEffect.TERMINAL_RESET))

    @Test fun ordinaryReplyAndFullPaletteFramesCanBeInspectedOffline() =
        exercise(false, full = true, cues = listOf(SceneEffect.BUBBLE_DRIFT, SceneEffect.TERMINAL_RESET))

    @Test fun draftDriftAndTerminalRecoverWithoutChangingTheReply() =
        exercise(false, cues = listOf(SceneEffect.DRAFT_TAKEOVER, SceneEffect.BUBBLE_DRIFT, SceneEffect.TERMINAL_RESET))

    @Test fun portraitTypeAndLocalStyleEchoRecoverWithoutChangingTheReply() =
        exercise(false, cues = listOf(SceneEffect.PORTRAIT_CREEP, SceneEffect.TYPE_LURCH, SceneEffect.STYLE_ECHO))

    @Test fun localCutStagesExistingGlitchesAndRecoversOnScreen() =
        exercise(false, localEdit = "PLAY 1:320 3:400 SWAP")

    @Test fun routedMarkFollowsDraftStateAndImmediateRecovery() = exercise(false, routed = true)

    private fun exercise(live: Boolean, realtime: Boolean = false, cues: List<SceneEffect> = commonCues, localEdit: String? = null, routed: Boolean = false, full: Boolean = false, slotDraft: Boolean = false) {
        val palette = cues.toSet()
        val app = compose.activity.application as MiraApplication
        if (live) assertTrue(app.firebaseReady)
        val trial = DirectorDraftTrial()
        val cloud = FirebaseAbstractStoryPlanner({ live && app.firebaseReady && BuildConfig.CLOUD_ENABLED }, BuildConfig.CLOUD_MODEL, trial)
        val accepted = AtomicReference<StoryProposal?>()
        val failure = AtomicReference<String?>()
        val replyShown = CompletableDeferred<Unit>()
        val planner = object : AbstractStoryPlanner {
            override suspend fun propose(context: AbstractStoryContext) = propose(context) { true }
            override suspend fun propose(context: AbstractStoryContext, stillCurrent: () -> Boolean): StoryProposal? {
                val all = requireNotNull(context.director)
                require(all.effects.containsAll(palette))
                val subset = if (full) all else all.copy(effects = if (localEdit == null && !routed) palette else palette + setOf(SceneEffect.ATMOSPHERE, SceneEffect.TEXT_GLITCH))
                val proposal = try {
                    if (live) {
                        evidence("director_network_request","started")
                        try {
                            cloud.propose(context.copy(director = subset), stillCurrent)
                        } finally {
                            if (trial.validatedSteps.isNotEmpty()) evidence("validated_draft", trial.validatedSteps.joinToString(" > ") { "${it.effect}/${it.face}/${it.durationMs}ms" })
                            evidence("draft_check", "first=${trial.first}, corrected=${trial.corrected}, correctionStarted=${trial.correctionStarted}, firstHint=${trial.firstHint}, correctedHint=${trial.correctedHint}, review=${trial.reviewChoice}")
                        }
                    } else {
                        val score = cues.joinToString(";") { "PLAY:${it.name}:ORIGINAL:500" }
                        val sample = """{"style":"ECHO","delivery":"DEADPAN","program":"$score"}"""
                        val wire = if (slotDraft) {
                            check(CloudStoryboard.usesCueSlots(subset))
                            """{"style":"ECHO","delivery":"DEADPAN","pace":"LINGER","opening":"BUBBLE_DRIFT__ORIGINAL","ending":"TERMINAL_RESET__STARE"}"""
                        } else if (routed) sample.dropLast(1) +
                            ""","route":"RING__LEFT__DRAFTING__DIM__TITLE__INPUT__TITLE_RIGHT_SLICE_LATE__REPLY","layers":"OPENING:TRACE:FIELD:FIELD:DRAFTING:0:100:1:10X15X60X45:5X0X-8X110X42X60:ASH:0X8P3X2P10X7;ENDING:WARP:REPLY:REPLY:ALWAYS:0:100:1:10X5X90X25:12X0X-8X110X45X60"}"""
                        else if (localEdit == null) sample else sample.dropLast(1) +
                            ""","motion":"OPENING:TITLE:6:0:50;ENDING:REPLY:-3:2:40","layers":"OPENING:CURSOR:TITLE:INPUT:DRAFTING:0:100:1;OPENING:GHOST:TITLE:TITLE:ALWAYS:0:100:1;ENDING:DIM:REPLY:REPLY:READING:0:100:1"}"""
                        CloudStoryboard.compile(wire,subset).proposal
                    }
                } catch (e: Exception) {
                    val causes = generateSequence<Throwable>(e) { it.cause }.take(5).toList()
                    val message = causes.joinToString(" ") { it.message.orEmpty() }.lowercase()
                    val kind = when {
                        "429" in message || "quota" in message || "resource_exhausted" in message -> "QUOTA"
                        "403" in message || "permission" in message -> "ACCESS"
                        "api key" in message -> "API_KEY"
                        "404" in message || "not found" in message -> "MODEL_OR_PROJECT_NOT_FOUND"
                        "app check" in message -> "APP_CHECK"
                        "unable to resolve" in message -> "NETWORK_DNS"
                        else -> causes.last().javaClass.simpleName
                    }
                    failure.set(kind)
                    evidence("director_error",kind)
                    throw e
                }
                if (proposal == null) failure.set(when {
                    trial.reviewChoice == "SKIP" -> "REVIEW_SKIPPED"
                    trial.corrected != null -> "CORRECTION_${trial.corrected}"
                    else -> "NO_ACCEPTED_PROPOSAL"
                })
                else {
                    val steps = requireNotNull(proposal.scene).steps
                    require(steps.size >= 2 && steps.all { it.effect.capability in subset.effects })
                    evidence(if (live) "gemini_validated_plan" else "offline_fixture_plan", steps.joinToString(" > ") { "${it.effect}(${it.durationMs}ms,${it.face})" })
                    evidence("plan_duration_ms",proposal.durationMs.toString())
                    evidence("plan_direction", "${proposal.scene?.style} / ${proposal.scene?.delivery}")
                    accepted.set(proposal)
                }
                return proposal
            }
        }
        val seed = if (SceneEffect.STYLE_ECHO in palette) listOf(Message("seed", 1, Role.USER, "nice lol")) else emptyList()
        val store = object : LocalStore {
            @Volatile var data = StoredData(stage=Stage.OBSESSION,intensity=2,language=Language.EN,
                messages=seed, nextTurn=seed.size + 1L, consent=Consent(horror=true,cloudStory=true,history=true))
            override suspend fun load() = data
            override suspend fun save(data: StoredData) { this.data = data }
        }
        val (question, normal) = when (args.getString("ordinaryTopic", "book")) {
            "book" -> "What should I bring to read on the train?" to "A short story collection is easy to pause between stops."
            "lunch" -> "What could I make with rice and eggs?" to "Try egg fried rice. Scramble the eggs first, then stir in the rice."
            "walk" -> "What should I pack for a short walk?" to "Water and a light jacket should be enough for a short walk."
            else -> error("Unknown synthetic conversation")
        }
        val draft = "unsent fixture"
        val performer = object : PrivateDialogueEngine {
            override suspend fun status() = Availability.AVAILABLE
            // This provider value is required for non-demo routing; the sentence and PLAY are test doubles.
            override suspend fun reply(context: DialogueContext) = DialogueResult.Generated(normal, Provider.ON_DEVICE)
            override suspend fun chooseScene(context: PrivateSceneContext): ScenePerformance {
                replyShown.await()
                return if (localEdit != null) requireNotNull(ScenePerformance.parse(localEdit)) else ScenePerformance(SceneUse.PLAY)
            }
        }
        val session = ChatSession(store,performer,planner,cloudBuildEnabled=true)
        lateinit var vm: MiraViewModel
        lateinit var rooms: ConversationRooms
        lateinit var shared: SharedMediaInbox
        val playhead = AtomicLong(0)
        val released = AtomicLong(-1)
        fun sceneTime(): Long = released.get().let { real -> playhead.get() + if (real < 0L) 0L else SystemClock.elapsedRealtime() - real }
        val nav = RoomNavigationState(index=ConversationRoomIndex())
        compose.runOnUiThread {
            val models = ViewModelProvider(compose.activity)
            rooms = models[ConversationRooms::class.java]
            shared = models[SharedMediaInbox::class.java]
            vm = ViewModelProvider(compose.activity, object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T:ViewModel> create(modelClass:Class<T>):T = MiraViewModel(app,session=session) as T
            })[MiraViewModel::class.java]
        }
        compose.setContent {
            if (realtime) MiraScreen(vm,rooms,nav,shared) {}
            else MiraScreen(vm,rooms,nav,shared,sceneClock=::sceneTime) {}
        }
        compose.waitUntil(20000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        compose.runOnUiThread { vm.setHorrorUnicode(true); vm.setHorrorAtmosphere(true); vm.setAutoDirector(true) }
        compose.waitUntil(10000) { vm.state.value.directorPreferences.let { it.enabled && it.atmosphere && !it.reducedMotion } }
        val message = if (seed.isEmpty()) question else "$question lol"
        compose.runOnUiThread { vm.chatDraft.value = draft; vm.send(message) }
        fun tag(name: String) = compose.onNodeWithTag(name,useUnmergedTree=true)
        compose.waitUntil(10000) { compose.onAllNodesWithTag("message_MIRA").fetchSemanticsNodes().isNotEmpty() }
        tag("message_MIRA").assertTextEquals(normal).assertIsDisplayed()
        if (live) evidence("ordinary_reply_visible", args.getString("ordinaryTopic", "book"))
        val restingX = tag("message_MIRA").getUnclippedBoundsInRoot().left.value
        val history = store.data.messages.toList()
        assertEquals(seed.map { it.text } + listOf(message, normal), history.map { it.text })
        val watcher = if (realtime) compose.runOnUiThread { DrawnBeats(compose.activity.window.decorView) } else null
        fun capture(label: String) {
            val directory = File(requireNotNull(app.externalCacheDir), if (live) "director-inspection" else "director-offline-control").apply { mkdirs() }
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            File(directory, "$label.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        }
        if (full) capture("before")
        replyShown.complete(Unit)
        compose.waitUntil(40000) { failure.get()!=null || vm.state.value.effect != null || !vm.state.value.busy }
        assertNull("Planner failed: ${failure.get()}",failure.get())
        val proposal = requireNotNull(accepted.get()) { "Director did not accept a plan before the session deadline" }
        val original = requireNotNull(proposal.scene)
        val scene = if (localEdit == null) original else original.copy(steps = listOf(
            original.steps.first().copy(durationMs = 320, moves = listOf(SurfaceMove(SceneSurface.REPLY, 6, 0, 50))),
            original.steps.last().copy(durationMs = 400, moves = listOf(SurfaceMove(SceneSurface.TITLE, -3, 2, 40)))))
        if (realtime) {
            try {
                compose.waitUntil(10000) { watcher!!.restoredAt > 0 }
                val frames = compose.runOnUiThread { watcher!!.seen.toList() }
                evidence("actual_frames",frames.joinToString(" > ") { "${it.first}@${it.second - frames.first().second}ms" })
                evidence("screen_recovery_from_first_beat_ms",(watcher!!.restoredAt - frames.first().second).toString())
                assertEquals("Drawn frame order must match the accepted plan",scene.steps.map { it.effect },frames.map { it.first })
            } finally { compose.runOnUiThread { watcher?.close() } }
        } else {
            assertEquals(proposal.copy(scene = scene, durationMs = SceneRules.playbackDuration(scene)), vm.state.value.effect?.envelope?.proposal)
            // Pause individual beats for reliable inspection on slow devices. Release the last beat to the normal monotonic clock.
            if (full) {
                tag("stop_effect").assertIsDisplayed()
                compose.mainClock.advanceTimeBy(64)
            }
            var offset = 0L
            for ((i,step) in scene.steps.withIndex()) {
                playhead.set(offset + 10)
                if (full) {
                    playhead.set(offset + step.durationMs / 2)
                    // The Compose test dispatcher schedules the playback loop's sample and redraw.
                    compose.mainClock.advanceTimeBy(96)
                    compose.waitForIdle()
                    drawableFaults.entries.firstOrNull { it.value == step.effect }?.let { marker ->
                        tag(marker.key).assertIsDisplayed()
                    }
                    tag("stop_effect").assertIsDisplayed()
                    capture("beat_${i + 1}")
                    evidence("captured_beat_${i + 1}", "${step.effect}, moves=${step.moves.size}, layers=${step.layers.map { it.op }}")
                    offset += step.durationMs
                    continue
                }
                val name = when(step.effect) {
                    SceneEffect.PORTRAIT_CREEP -> "portrait_creep"
                    SceneEffect.TYPE_LURCH -> "type_lurch"
                    SceneEffect.STYLE_ECHO -> "style_echo"
                    SceneEffect.ACROSTIC_REPLY -> "acrostic_reply"
                    SceneEffect.BUBBLE_DRIFT -> "bubble_drift"
                    SceneEffect.TERMINAL_RESET -> "mira_terminal"
                    SceneEffect.FALSE_DISMISS -> "phantom_dismiss"
                    SceneEffect.DRAFT_TAKEOVER -> "phantom_draft"
                    SceneEffect.STATUS_ECHO -> "illusion_caption"
                    else -> error("Unexpected cue")
                }
                compose.waitUntil(8000) {
                    val element = compose.onAllNodesWithTag(name,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()
                    element && (step.effect != SceneEffect.STATUS_ECHO ||
                        compose.onAllNodesWithTag("phantom_draft",useUnmergedTree=true).fetchSemanticsNodes().isEmpty())
                }
                tag(name).assertIsDisplayed()
                if (routed) {
                    playhead.set(offset + step.durationMs / 2)
                    tag("scene_route_mark").assertIsDisplayed()
                    if (i == 0) {
                        compose.runOnUiThread { vm.chatDraft.value = "" }
                        tag("scene_route_mark").assertDoesNotExist()
                        compose.runOnUiThread { vm.chatDraft.value = draft }
                        tag("scene_route_mark").assertIsDisplayed()
                    }
                    if (i == scene.steps.lastIndex) tag("stop_effect").performClick()
                }
                if (localEdit != null && i == 0) {
                    playhead.set(step.durationMs / 2)
                    compose.waitUntil(8000) { tag("message_MIRA").getUnclippedBoundsInRoot().left.value > restingX + 4f }
                    tag("scene_layer_cursor").assertIsDisplayed()
                    compose.runOnUiThread { vm.chatDraft.value = "" }
                    tag("scene_layer_cursor").assertDoesNotExist()
                    compose.runOnUiThread { vm.chatDraft.value = draft }
                    tag("scene_layer_cursor").assertIsDisplayed()
                }
                assertEquals(draft,vm.chatDraft.value)
                assertEquals(history,store.data.messages)
                evidence("screen_beat_${i+1}","${step.effect} -> $name")
                offset += step.durationMs
            }
            released.set(SystemClock.elapsedRealtime())
        }
        compose.waitUntil(8000) { vm.state.value.effect == null && !vm.state.value.busy }
        for (name in drawableFaults.keys + listOf("scene_route_mark","scene_layer_cursor","phantom_dismiss","phantom_draft","illusion_caption","stop_effect","acrostic_reply","bubble_drift","mira_terminal","portrait_creep","type_lurch","style_echo")) tag(name).assertDoesNotExist()
        tag("message_MIRA").assertTextEquals(normal)
        tag("chat_input").assertTextEquals(draft)
        if (localEdit != null) assertEquals(restingX, tag("message_MIRA").getUnclippedBoundsInRoot().left.value, 0.5f)
        assertEquals(history,store.data.messages)
        if (full) capture("recovered")
        evidence("screen_recovered","yes; original ordinary reply, unsent draft and history intact")
        evidence("local_performer","fixture ${localEdit ?: "PLAY"}; no real Nano inference")
    }
}


/** Observe real Android draws without talking to the test clock or waiting for Compose to become idle. */
@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
internal class DrawnTags(private val decor: View, private val observe: (Map<String, androidx.compose.ui.geometry.Rect>) -> Unit) : ViewTreeObserver.OnDrawListener {
    private fun findRoot(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) findRoot(view.getChildAt(i))?.let { return it }
        return null
    }
    private val root = requireNotNull(findRoot(decor))
    init { decor.viewTreeObserver.addOnDrawListener(this) }
    override fun onDraw() {
        val tags = mutableMapOf<String, androidx.compose.ui.geometry.Rect>()
        fun visit(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.TestTag)?.let { tag ->
                val bounds = node.boundsInWindow
                if (!bounds.isEmpty) tags[tag] = bounds
            }
            node.children.forEach(::visit)
        }
        visit(root.semanticsOwner.unmergedRootSemanticsNode)
        observe(tags)
    }
    fun close() = decor.viewTreeObserver.removeOnDrawListener(this)
}

// Only these primary effects have distinct frame markers in this live comparison.
private val drawableFaults = mapOf(
    "glitch_header_shift" to SceneEffect.HEADER_SHIFT,
    "glitch_title_roll" to SceneEffect.TITLE_ROLL,
    "glitch_divider_slip" to SceneEffect.DIVIDER_SLIP,
    "glitch_composer_echo" to SceneEffect.COMPOSER_ECHO,
    "bubble_drift" to SceneEffect.BUBBLE_DRIFT,
    "type_lurch" to SceneEffect.TYPE_LURCH,
    "portrait_creep" to SceneEffect.PORTRAIT_CREEP,
    "mira_terminal" to SceneEffect.TERMINAL_RESET,
)

private class DrawnBeats(decor: View) {
    val seen = mutableListOf<Pair<SceneEffect,Long>>()
    @Volatile var restoredAt = 0L
        private set
    private val watcher = DrawnTags(decor) { observe(it.keys) }
    private fun observe(tags: Set<String>) {
        if (restoredAt != 0L) return
        val now = SystemClock.elapsedRealtime()
        if ("stop_effect" !in tags) {
            if (seen.isNotEmpty()) restoredAt = now
            return
        }
        val cue = when {
            "phantom_draft" in tags -> SceneEffect.DRAFT_TAKEOVER
            "phantom_dismiss" in tags -> SceneEffect.FALSE_DISMISS
            else -> drawableFaults.entries.firstOrNull { it.key in tags }?.value
                ?: SceneEffect.STATUS_ECHO.takeIf { "illusion_caption" in tags } ?: return
        }
        if (seen.lastOrNull()?.first != cue) seen += cue to now
    }
    fun close() = watcher.close()
}
