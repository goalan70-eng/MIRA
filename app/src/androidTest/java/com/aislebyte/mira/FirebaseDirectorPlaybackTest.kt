package com.aislebyte.mira

import android.os.Bundle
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
        exercise(true, realtime = args.getString("observeRealtime") == "true")
    }

    @Test fun offlineControlPlaysOnChatScreen() = exercise(false, realtime = args.getString("observeRealtime") == "true")

    @Test fun draftDriftAndTerminalRecoverWithoutChangingTheReply() =
        exercise(false, cues = listOf(SceneEffect.DRAFT_TAKEOVER, SceneEffect.BUBBLE_DRIFT, SceneEffect.TERMINAL_RESET))

    @Test fun portraitTypeAndLocalStyleEchoRecoverWithoutChangingTheReply() =
        exercise(false, cues = listOf(SceneEffect.PORTRAIT_CREEP, SceneEffect.TYPE_LURCH, SceneEffect.STYLE_ECHO))

    private fun exercise(live: Boolean, realtime: Boolean = false, cues: List<SceneEffect> = commonCues) {
        val palette = cues.toSet()
        val app = compose.activity.application as MiraApplication
        if (live) assertTrue(app.firebaseReady)
        val cloud = FirebaseAbstractStoryPlanner({ live && app.firebaseReady && BuildConfig.CLOUD_ENABLED }, BuildConfig.CLOUD_MODEL)
        val accepted = AtomicReference<StoryProposal?>()
        val failure = AtomicReference<String?>()
        val replyShown = CompletableDeferred<Unit>()
        val planner = object : AbstractStoryPlanner {
            override suspend fun propose(context: AbstractStoryContext) = propose(context) { true }
            override suspend fun propose(context: AbstractStoryContext, stillCurrent: () -> Boolean): StoryProposal? {
                val all = requireNotNull(context.director)
                require(all.effects.containsAll(palette))
                val subset = all.copy(effects = palette)
                val proposal = try {
                    if (live) {
                        evidence("director_network_request","started")
                        cloud.propose(context.copy(director = subset), stillCurrent)
                    } else {
                        val sample = """{"style":"ECHO","delivery":"DEADPAN","pace":"EVEN","opening":"${cues[0]}__ORIGINAL","middle":"${cues[1]}__ORIGINAL","ending":"${cues[2]}__ORIGINAL"}"""
                        CloudStoryboard.compile(sample,subset).proposal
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
                if (proposal == null) failure.set("NO_ACCEPTED_PROPOSAL")
                else {
                    val steps = requireNotNull(proposal.scene).steps
                    require(steps.size >= 2 && steps.all { it.effect in palette })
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
        val normal = "I see. How did that go?"
        val draft = "unsent fixture"
        val performer = object : PrivateDialogueEngine {
            override suspend fun status() = Availability.AVAILABLE
            // This provider value is required for non-demo routing; the sentence and PLAY are test doubles.
            override suspend fun reply(context: DialogueContext) = DialogueResult.Generated(normal, Provider.ON_DEVICE)
            override suspend fun chooseScene(context: PrivateSceneContext): SceneUse {
                replyShown.await()
                return SceneUse.PLAY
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
        val message = if (seed.isEmpty()) "다른 AI와 이야기했어" else "다른 AI와 이야기했어 lol"
        compose.runOnUiThread { vm.chatDraft.value = draft; vm.send(message) }
        fun tag(name: String) = compose.onNodeWithTag(name,useUnmergedTree=true)
        compose.waitUntil(10000) { compose.onAllNodesWithTag("message_MIRA").fetchSemanticsNodes().isNotEmpty() }
        tag("message_MIRA").assertTextEquals(normal).assertIsDisplayed()
        val history = store.data.messages.toList()
        assertEquals(seed.map { it.text } + listOf(message, normal), history.map { it.text })
        val watcher = if (realtime) compose.runOnUiThread { DrawnBeats(compose.activity.window.decorView) } else null
        replyShown.complete(Unit)
        compose.waitUntil(40000) { failure.get()!=null || vm.state.value.effect != null || !vm.state.value.busy }
        assertNull("Planner failed: ${failure.get()}",failure.get())
        val proposal = requireNotNull(accepted.get()) { "Director did not accept a plan before the session deadline" }
        val scene = requireNotNull(proposal.scene)
        if (realtime) {
            try {
                compose.waitUntil(10000) { watcher!!.restoredAt > 0 }
                val frames = compose.runOnUiThread { watcher!!.seen.toList() }
                evidence("actual_frames",frames.joinToString(" > ") { "${it.first}@${it.second - frames.first().second}ms" })
                evidence("screen_recovery_from_first_beat_ms",(watcher!!.restoredAt - frames.first().second).toString())
                assertEquals("Drawn frame order must match the accepted plan",scene.steps.map { it.effect },frames.map { it.first })
            } finally { compose.runOnUiThread { watcher?.close() } }
        } else {
            assertEquals(proposal,vm.state.value.effect?.envelope?.proposal)
            // Pause individual beats for reliable inspection on slow devices. Release the last beat to the normal monotonic clock.
            var offset = 0L
            for ((i,step) in scene.steps.withIndex()) {
                playhead.set(offset + 10)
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
                assertEquals(draft,vm.chatDraft.value)
                assertEquals(history,store.data.messages)
                evidence("screen_beat_${i+1}","${step.effect} -> $name")
                offset += step.durationMs
            }
            released.set(SystemClock.elapsedRealtime())
        }
        compose.waitUntil(8000) { vm.state.value.effect == null && !vm.state.value.busy }
        for (name in listOf("phantom_dismiss","phantom_draft","illusion_caption","stop_effect","acrostic_reply","bubble_drift","mira_terminal","portrait_creep","type_lurch","style_echo")) tag(name).assertDoesNotExist()
        tag("message_MIRA").assertTextEquals(normal)
        tag("chat_input").assertTextEquals(draft)
        assertEquals(history,store.data.messages)
        evidence("screen_recovered","yes; original ordinary reply, unsent draft and history intact")
        evidence("local_performer","fixture PLAY; no real Nano inference")
    }
}


/** Observe real Android draws without talking to the test clock or waiting for Compose to become idle. */
@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
private class DrawnBeats(private val decor: View) : ViewTreeObserver.OnDrawListener {
    val seen = mutableListOf<Pair<SceneEffect,Long>>()
    @Volatile var restoredAt = 0L
        private set
    private fun findRoot(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) findRoot(view.getChildAt(i))?.let { return it }
        return null
    }
    private val root = requireNotNull(findRoot(decor))
    init { decor.viewTreeObserver.addOnDrawListener(this) }
    override fun onDraw() {
        if (restoredAt != 0L) return
        val tags = mutableSetOf<String>()
        fun visit(node: SemanticsNode) {
            val tag = node.config.getOrNull(SemanticsProperties.TestTag)
            if (tag != null && !node.boundsInWindow.isEmpty) tags += tag
            node.children.forEach(::visit)
        }
        visit(root.semanticsOwner.unmergedRootSemanticsNode)
        val now = SystemClock.elapsedRealtime()
        if ("stop_effect" !in tags) {
            if (seen.isNotEmpty()) restoredAt = now
            return
        }
        val cue = when {
            "phantom_draft" in tags -> SceneEffect.DRAFT_TAKEOVER
            "phantom_dismiss" in tags -> SceneEffect.FALSE_DISMISS
            "illusion_caption" in tags -> SceneEffect.STATUS_ECHO
            else -> return
        }
        if (seen.lastOrNull()?.first != cue) seen += cue to now
    }
    fun close() = decor.viewTreeObserver.removeOnDrawListener(this)
}
