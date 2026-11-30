package com.aislebyte.mira

import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.ai.FirebaseAbstractStoryPlanner
import com.aislebyte.mira.avatar.*
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * Strictly opt-in live cloud check across App Check, Story Director, Photo Quiz Rules, and Avatar Image Generation.
 * Never logs prompts, raw responses, keys, or App Check tokens.
 */
@RunWith(AndroidJUnit4::class)
class LiveCloudIntegrationTest {
    private fun report(key: String, value: String) {
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString(key, value) })
    }

    private fun requireOptIn(): MiraApplication {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Requires verifyLiveCloudStack=true", args.getString("verifyLiveCloudStack") == "true")
        val expected = requireNotNull(args.getString("expectedProjectId")) { "expectedProjectId required" }
        assertEquals(expected, FirebaseApp.getInstance().options.projectId)
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication
        assertTrue("Firebase not initialized", app.firebaseReady)
        assertTrue("No validated cloud connection", app.hasCloudConnection())
        return app
    }

    @Test fun verifyAppCheckTokenExchange() {
        requireOptIn()
        val started = System.nanoTime()
        val token = Tasks.await(FirebaseAppCheck.getInstance().getAppCheckToken(true), 30, TimeUnit.SECONDS)
        assertTrue("Empty App Check token", token.token.isNotBlank())
        assertTrue("Expired App Check token", token.expireTimeMillis > System.currentTimeMillis())
        report("appcheck_status", "OK elapsed_ms=${(System.nanoTime() - started) / 1_000_000}")
    }

    @Test fun verifyCloudStoryDirector() = runBlocking {
        val app = requireOptIn()
        assertTrue("CLOUD_ENABLED must be true", BuildConfig.CLOUD_ENABLED)
        val preferences = DirectorPreferences(enabled = true, unicode = true, atmosphere = true, closeUp = true, reducedMotion = false)
        val director = requireNotNull(SceneRules.context(preferences, 2, EventTrigger.CHAT))
        val context = AbstractStoryContext(Stage.OBSESSION, Emotion.JEALOUS, director.intensityLimit, 1, director)
        val trial = DirectorDraftTrial()
        val planner = FirebaseAbstractStoryPlanner({ app.firebaseReady && BuildConfig.CLOUD_ENABLED }, BuildConfig.CLOUD_MODEL, trial)
        val started = System.nanoTime()
        val proposal = withTimeout(45_000) { planner.propose(context) }
        val elapsed = (System.nanoTime() - started) / 1_000_000
        report("story_director_status", "first=${trial.first} firstHint=${trial.firstHint} corrected=${trial.corrected} correctedHint=${trial.correctedHint} accepted=${proposal != null} elapsed_ms=$elapsed model=${BuildConfig.CLOUD_MODEL}")
        assertNotNull("Story director returned no valid proposal (first=${trial.first}/${trial.firstHint}, corrected=${trial.corrected}/${trial.correctedHint})", proposal)
        val scene = requireNotNull(proposal!!.scene)
        assertTrue("Scene failed local validation", SceneRules.valid(scene, proposal.durationMs, proposal.intensity, director))
    }

    @Test fun verifyCloudPhotoQuizRules() = runBlocking {
        val app = requireOptIn()
        assertTrue("GAME_CLOUD_ENABLED must be true", BuildConfig.GAME_CLOUD_ENABLED)
        val started = System.nanoTime()
        val rules = withTimeout(30_000) { app.photoQuizRuleDirector.propose() }
        val elapsed = (System.nanoTime() - started) / 1_000_000
        report("photo_quiz_rules_status", "accepted=${rules != null} focus=${rules?.focus} options=${rules?.options} elapsed_ms=$elapsed model=${BuildConfig.CLOUD_MODEL}")
        assertNotNull("Photo quiz rule director returned no valid rule", rules)
        assertTrue("Option count out of bounds", rules!!.options in 2..4)
    }

    @Test fun verifyCloudAvatarGeneration() = runBlocking {
        val app = requireOptIn()
        assertTrue("AVATAR_CLOUD_ENABLED must be true", BuildConfig.AVATAR_CLOUD_ENABLED)
        val generator = FirebaseAvatarGenerator(
            configured = { app.firebaseReady && BuildConfig.AVATAR_CLOUD_ENABLED },
            modelName = BuildConfig.AVATAR_CLOUD_MODEL,
            connected = app::hasCloudConnection,
        )
        val prefs = AvatarPreferences(
            gender = AvatarGender.WOMAN,
            mood = AvatarMood.BRIGHT,
            hair = AvatarHair.LONG,
            hairColor = AvatarHairColor.SILVER,
            eyes = AvatarEyes.SHARP,
            outfit = AvatarOutfit.COZY,
            style = AvatarStyle.ANIME,
        )
        val started = System.nanoTime()
        val image = try {
            withTimeout(60_000) { generator.generate(AvatarRequest(prefs, AvatarVariation.ROUNDED_DAYLIGHT)) }
        } catch (e: AvatarGenerationException) {
            val causeType = e.cause?.javaClass?.simpleName ?: "none"
            report("avatar_status", "FAILED notice=${e.notice} causeType=$causeType elapsed_ms=${(System.nanoTime() - started) / 1_000_000}")
            throw AssertionError("Avatar generation failed: notice=${e.notice}, causeType=$causeType")
        }
        val elapsed = (System.nanoTime() - started) / 1_000_000
        assertTrue("Generated avatar must be marked cloudGenerated", image.cloudGenerated)
        val decoded = BitmapFactory.decodeByteArray(image.png, 0, image.png.size)
        assertNotNull("Generated PNG failed to decode", decoded)
        val dims = "${decoded!!.width}x${decoded.height}"
        decoded.recycle()
        report("avatar_status", "OK bytes=${image.png.size} dims=$dims elapsed_ms=$elapsed model=${BuildConfig.AVATAR_CLOUD_MODEL}")
    }
}
