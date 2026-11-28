package com.aislebyte.mira

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.ai.FirebaseAbstractStoryPlanner
import com.google.firebase.FirebaseApp
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** One opt-in director session (one draft, then up to one review) with synthetic enum-only state. Never reads personal stores. */
@RunWith(AndroidJUnit4::class)
class FirebaseStoryDirectorConnectionTest {
    @Test fun measureThreeSyntheticDirectorTrials() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("verifyDirectorDiversity") == "true")
        check(BuildConfig.CLOUD_ENABLED && !BuildConfig.AVATAR_CLOUD_ENABLED)
        val sprint = "fb-ailogic26vrt-3329"
        check(args.getString("expectedProjectId") == sprint && FirebaseApp.getInstance().options.projectId == sprint)
        val app = instrumentation.targetContext.applicationContext as MiraApplication
        check(app.firebaseReady)
        fun report(name: String, detail: String) = instrumentation.sendStatus(0, Bundle().apply { putString(name, detail) })
        val options = DirectorPreferences(enabled = true, atmosphere = true, unicode = true, closeUp = true, reducedMotion = false)
        val director = requireNotNull(SceneRules.context(options, 2, EventTrigger.CHAT))
        val combinations = mutableSetOf<String>()
        val capabilities = mutableSetOf<String>()
        var firstPass = 0
        var attemptedRepair = 0
        var repaired = 0
        var accepted = 0
        for (sample in 1..3) {
            val trial = DirectorDraftTrial()
            val planner = FirebaseAbstractStoryPlanner({ app.firebaseReady }, BuildConfig.CLOUD_MODEL, trial)
            val context = AbstractStoryContext(Stage.OBSESSION, Emotion.CALM, 2, 1, director)
            var failure = "none"
            val proposal = try { withTimeout(60_000) { planner.propose(context) } }
            catch (e: TimeoutCancellationException) { failure = "timeout"; null }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { failure = e.javaClass.simpleName; null }
            if (trial.first == StoryboardStatus.ACCEPTED) firstPass++
            if (trial.correctionStarted) attemptedRepair++
            if (trial.corrected == StoryboardStatus.ACCEPTED) repaired++
            val scene = proposal?.scene
            if (scene != null) {
                check(SceneRules.valid(scene, proposal.durationMs, proposal.intensity, director))
                accepted++
                // Count ordered visual operations and their surfaces. Color, face and duration do not create a new combination.
                val key = scene.steps.mapIndexed { index, step ->
                    val parts = mutableListOf(step.effect.name)
                    parts += step.moves.map { "MOVE-${it.surface}" }
                    parts += step.layers.map { cue ->
                        val op = if (cue.trace?.origin != null) "MORPH" else cue.op.name
                        capabilities.add(op)
                        "${op}-${cue.from}-${cue.to}-${cue.trace?.playback ?: ""}"
                    }
                    if (step.backdrop) parts.add("BACKDROP")
                    scene.route?.leg(index)?.let { leg ->
                        capabilities.add("ROUTE")
                        if (leg.arrival != RouteArrival.NONE && !leg.last) capabilities.add("WAYPOINT")
                        parts.add("ROUTE-${leg.from}-${leg.to}-${leg.bend}-${leg.arrival}")
                    }
                    scene.glyphPath?.anchorAt(index)?.let { parts.add("GLYPH-$it") }
                    parts.joinToString("+")
                }.joinToString(">")
                combinations.add(key)
                report("composition_$sample", key)
            }
            report("trial_$sample", "first=${trial.first ?: "NO_DRAFT"} correction=${trial.correctionStarted} corrected=${trial.corrected ?: "NONE"} accepted=${scene != null} error=$failure")
        }
        report("diversity_summary", "model=${BuildConfig.CLOUD_MODEL} samples=3 first=$firstPass repairs=$attemptedRepair corrected=$repaired accepted=$accepted combinations=${combinations.size} operations=$capabilities")
        assertTrue("No accepted plan in three trials", accepted > 0)
    }

    @Test fun explicitlyAuthorizedCloudPlanPassesLocalValidation() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Requires verifyCloudDirector=true and explicit billing/quota confirmation",
            args.getString("verifyCloudDirector") == "true")
        assertTrue("Use an explicitly enabled cloud-story test build", BuildConfig.CLOUD_ENABLED)
        assertFalse("Image generation must remain disabled", BuildConfig.AVATAR_CLOUD_ENABLED)
        val app = instrumentation.targetContext.applicationContext as MiraApplication
        assertTrue("Firebase must be configured", app.firebaseReady)
        val expectedProject = args.getString("expectedProjectId")
        assertTrue("An explicitly selected project ID is required", !expectedProject.isNullOrBlank())
        assertEquals("The selected Firebase project does not match", expectedProject,
            FirebaseApp.getInstance().options.projectId)
        val scenario = args.getString("directorScenario") ?: "full"
        require(scenario in setOf("full", "text_only", "after_recovery"))
        val interrupted = scenario == "after_recovery"
        val preferences = DirectorPreferences(enabled = true, unicode = true,
            atmosphere = scenario != "text_only", closeUp = scenario != "text_only", reducedMotion = false)
        val history = if (interrupted) DirectorHistory(SceneStyle.ECHO, setOf(SceneEffect.TEXT_GLITCH), interrupted = true)
            else DirectorHistory()
        val state = ChatState(loaded = true, directorPreferences = preferences, directorHistory = history,
            data = StoredData(stage = Stage.OBSESSION, intensity = 2,
                consent = Consent(horror = true, cloudStory = true)))
        val director = requireNotNull(SceneRules.context(preferences, 2, EventTrigger.CHAT, history))
        val context = AbstractStoryContext(Stage.OBSESSION, Emotion.JEALOUS, director.intensityLimit,
            state.data.nextEventSequence, director)
        val planner = FirebaseAbstractStoryPlanner({ app.firebaseReady && BuildConfig.CLOUD_ENABLED }, BuildConfig.CLOUD_MODEL)
        instrumentation.sendStatus(0, Bundle().apply {
            putString("director_scenario", scenario)
            putInt("intensity_limit", director.intensityLimit)
            putBoolean("cloud_director_request_attempted", true)
            putBoolean("private_dialogue_called", false)
            putBoolean("image_model_called", false)
            putBoolean("personal_store_accessed_by_probe", false)
        })
        val started = System.nanoTime()
        val proposal = try {
            withTimeout(25_000) { planner.propose(context) }
        } catch (e: Exception) {
            val message = e.message.orEmpty().lowercase()
            val category = when {
                e is TimeoutCancellationException -> "TIMEOUT"
                "app check" in message || "appcheck" in message -> "APP_CHECK"
                "429" in message || "quota" in message || "resource_exhausted" in message -> "QUOTA"
                "403" in message || "permission_denied" in message -> "ACCESS_OR_API_SETUP"
                "404" in message || "not_found" in message -> "MODEL_OR_API_NOT_FOUND"
                else -> "CONNECTION_OR_PROVIDER"
            }
            instrumentation.sendStatus(0, Bundle().apply {
                putBoolean("real_cloud_scene_verified", false)
                putString("cloud_failure_category", category)
            })
            fail("Cloud director request failed [$category]. Raw errors, tokens and responses are omitted.")
            return@runBlocking
        }
        assertNotNull("Cloud returned no proposal matching the strict local contract", proposal)
        val accepted = requireNotNull(proposal)
        assertEquals(EventType.DIRECTED_SCENE, accepted.type)
        val scene = requireNotNull(accepted.scene)
        assertTrue("Cloud proposal exceeded allowed effects, timing or intensity",
            SceneRules.valid(scene, accepted.durationMs, accepted.intensity, director))
        val event = EventEnvelope(UUID.randomUUID().toString(), accepted, state.data.revision,
            state.data.nextEventSequence, StorySource.CLOUD, director = director)
        val validator = HorrorEventValidator()
        assertTrue(validator.validate(event, state, emptySet(), null, 0))
        assertFalse("An already consumed event must not execute again",
            validator.validate(event, state, setOf(event.id), null, 0))
        assertFalse("Cloud cannot restore withdrawn horror consent", validator.validate(event,
            state.copy(data = state.data.copy(consent = Consent())), emptySet(), null, 0))
        assertFalse("Cloud cannot change the personality stage", validator.validate(event,
            state.copy(data = state.data.copy(stage = Stage.ASSISTANT)), emptySet(), null, 0))
        assertEquals(EffectPhase.RECOVER,
            SceneTimeline.at(scene, accepted.durationMs, accepted.durationMs - 1).phase)
        assertEquals(EffectPhase.NORMAL, SceneTimeline.at(scene, accepted.durationMs, accepted.durationMs).phase)
        instrumentation.sendStatus(0, Bundle().apply {
            putBoolean("real_cloud_scene_verified", true)
            putBoolean("local_event_validation_verified", true)
            putBoolean("duplicate_and_consent_guards_verified", true)
            putBoolean("ui_playback_executed", false)
            putString("cloud_scene_style", scene.style.name)
            putString("cloud_scene_effects", scene.steps.joinToString(",") { it.effect.name })
            putLong("cloud_scene_duration_ms", accepted.durationMs)
            putLong("cloud_director_elapsed_ms", (System.nanoTime() - started) / 1_000_000)
        })
    }
}
