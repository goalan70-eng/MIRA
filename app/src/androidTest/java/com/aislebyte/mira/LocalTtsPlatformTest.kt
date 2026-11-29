package com.aislebyte.mira

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.Language
import com.aislebyte.mira.voice.AndroidLocalSpeechOutput
import com.aislebyte.mira.voice.OfflineVoiceDescriptor
import com.aislebyte.mira.voice.OfflineVoicePolicy
import com.aislebyte.mira.voice.VoiceOutputEvent
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import com.aislebyte.mira.voice.VoiceReadiness
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real installed-engine synthesis only. No model, microphone, voice download, or audio file. */
@RunWith(AndroidJUnit4::class)
class LocalTtsPlatformTest {
    @Test fun englishInstalledOfflineVoiceOrGracefulUnavailability() = verify(Language.EN, Locale.US)
    @Test fun koreanInstalledOfflineVoiceOrGracefulUnavailability() = verify(Language.KO, Locale.KOREA)

    @Test fun reconnectsAfterInstalledEngineIsStoppedOnEmulator() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue(
            InstrumentationRegistry.getArguments().getString("verifyTtsReconnect") == "true" &&
                android.os.Build.FINGERPRINT.startsWith("google/sdk_gphone"),
        )
        val engine = "com.google.android.tts"
        ActivityScenario.launch(MainActivity::class.java).use {
            runBlocking {
                val context = instrument.targetContext
                val output = withContext(Dispatchers.Main.immediate) {
                    val probe = TextToSpeech(context, null)
                    try { assertEquals(engine, probe.defaultEngine) } finally { probe.shutdown() }
                    AndroidLocalSpeechOutput(context)
                }
                try {
                    assertEquals(VoiceReadiness.READY, output.checkReadiness(Language.EN))
                    instrument.uiAutomation.executeShellCommand("am force-stop $engine")
                        .let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() } }
                    // Let the live adapter observe the disconnect before the next readiness request.
                    val disconnected = withContext(Dispatchers.Main.immediate) {
                        output.speak("Synthetic offline speech check.", "pre-reconnect") { }
                    }
                    assertFalse("The stopped engine must reject playback", disconnected)
                    assertEquals(VoiceReadiness.READY, output.checkReadiness(Language.EN))
                    val terminal = CompletableDeferred<Boolean>()
                    withContext(Dispatchers.Main.immediate) {
                        assertTrue(output.speak("Local synthesis is available again.", "reconnected") { event ->
                            if (event == VoiceOutputEvent.Finished) terminal.complete(true)
                            if (event == VoiceOutputEvent.Failed) terminal.complete(false)
                        })
                    }
                    assertEquals(true, withTimeoutOrNull(30_000) { terminal.await() })
                } finally {
                    withContext(Dispatchers.Main.immediate) { output.close() }
                }
            }
        }
    }

    private fun verify(language: Language, locale: Locale) {
        ActivityScenario.launch(MainActivity::class.java).use {
            runBlocking {
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                val inventory = try {
                    readInstalledVoices()
                } catch (e: Exception) {
                    instrumentation.sendStatus(0, Bundle().apply {
                        putString("tts_language", language.name)
                        putString("tts_outcome", "inventory_failed")
                    })
                    throw AssertionError("Could not verify the installed voice inventory for ${language.name}", e)
                }
                val eligible = OfflineVoicePolicy.select(inventory, locale)
                var outcome = "playback_not_verified"
                var ready = false
                var accepted = false
                var started = false
                var finished = false
                var failed = false
                var byteCount = 0L
                var ranges = 0
                val terminal = CompletableDeferred<Unit>()
                val output = withContext(Dispatchers.Main.immediate) {
                    AndroidLocalSpeechOutput(instrumentation.targetContext)
                }
                try {
                    val readiness = output.checkReadiness(language)
                    assertNotEquals("Adapter readiness check timed out", VoiceReadiness.TIMED_OUT, readiness)
                    ready = readiness == VoiceReadiness.READY
                    assertEquals("Adapter readiness must agree with installed offline voice inventory", eligible != null, ready)
                    withContext(Dispatchers.Main.immediate) {
                        // These are fixed public test phrases, never user conversation.
                        val phrase = if (language == Language.KO) "기기 내부 음성 합성 확인 문장입니다." else "This is a local speech synthesis test."
                        accepted = output.speak(phrase, "platform-${language.name}") { event ->
                            assertEquals(Looper.getMainLooper(), Looper.myLooper())
                            when (event) {
                                VoiceOutputEvent.Started -> started = true
                                is VoiceOutputEvent.Range -> ranges++
                                is VoiceOutputEvent.AudioGenerated -> byteCount += event.bytes
                                VoiceOutputEvent.Finished -> { finished = true; terminal.complete(Unit) }
                                VoiceOutputEvent.Failed -> { failed = true; terminal.complete(Unit) }
                            }
                        }
                    }
                    if (eligible == null) {
                        assertFalse(ready)
                        assertFalse(accepted)
                        assertFalse(started)
                        assertEquals(0L, byteCount)
                        outcome = "no_installed_offline_voice"
                        org.junit.Assume.assumeTrue("No installed offline voice for ${locale.toLanguageTag()}", false)
                    } else {
                        assertTrue("Offline speech must be accepted while the test Activity is foreground", accepted)
                        assertNotNull("Installed engine must reach a terminal callback", withTimeoutOrNull(30_000) { terminal.await() })
                        assertTrue("Playback start callback must be observed", started)
                        assertFalse("Engine must not report synthesis/playback failure", failed)
                        assertTrue("Engine must finish the public test phrase", finished)
                        assertTrue("Real engine must report synthesized audio byte count", byteCount > 0L)
                        outcome = "synthesized"
                    }
                } finally {
                    val failedBeforeCleanup = failed
                    withContext(Dispatchers.Main.immediate) {
                        output.stop()
                        output.stop()
                        output.close()
                        output.close()
                    }
                    // Explicitly separate readiness, playback callbacks, and synthesis evidence.
                    instrumentation.sendStatus(0, Bundle().apply {
                        putString("tts_language", language.name)
                        putString("tts_outcome", outcome)
                        putInt("tts_installed_offline_candidates", inventory.count { !it.networkRequired && it.installed && it.locale.language == locale.language })
                        putBoolean("tts_ready", ready)
                        putBoolean("tts_accepted", accepted)
                        putBoolean("tts_started", started)
                        putBoolean("tts_finished", finished)
                        putBoolean("tts_failed", failedBeforeCleanup)
                        putLong("tts_audio_bytes", byteCount)
                        putInt("tts_ranges", ranges)
                    })
                }
            }
        }
    }

    private suspend fun readInstalledVoices(): List<OfflineVoiceDescriptor> = withContext(Dispatchers.Main.immediate) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val handler = Handler(Looper.getMainLooper())
        var probe: TextToSpeech? = null
        try {
            withTimeoutOrNull(10_000) {
                suspendCancellableCoroutine<List<OfflineVoiceDescriptor>> { continuation ->
                    // Post even a synchronous constructor callback until probe has been assigned.
                    try {
                        probe = TextToSpeech(context) { status ->
                            handler.post {
                                if (continuation.isActive) {
                                    try {
                                        check(status == TextToSpeech.SUCCESS) { "TTS inventory initialization failed ($status)" }
                                        val voices = checkNotNull(probe?.voices) { "TTS returned no inventory" }
                                        continuation.resume(voices.map { voice ->
                                            OfflineVoiceDescriptor(voice.name, voice.locale, voice.isNetworkConnectionRequired,
                                                !voice.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))
                                        })
                                    } catch (e: RuntimeException) {
                                        continuation.resumeWithException(e)
                                    }
                                }
                            }
                        }
                    } catch (e: RuntimeException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }
                    continuation.invokeOnCancellation { handler.post { runCatching { probe?.shutdown() } } }
                }
            } ?: error("Timed out querying TTS inventory")
        } finally {
            runCatching { probe?.shutdown() }
        }
    }
}
