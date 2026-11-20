package com.aislebyte.mira

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.firebase.appcheck.FirebaseAppCheck
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit opt-in network check. No model generation, token text, prompts or responses are emitted. */
@RunWith(AndroidJUnit4::class)
class FirebaseAppCheckConnectionTest {
    @Test fun explicitlyAuthorizedTokenExchangeWithoutGeminiCall() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assumeTrue("App Check network verification requires verifyAppCheck=true",
            InstrumentationRegistry.getArguments().getString("verifyAppCheck") == "true")
        val app = instrumentation.targetContext.applicationContext as MiraApplication
        assertTrue("Import the real Android Firebase configuration before this test", app.firebaseReady)
        val started = System.nanoTime()
        val result = try {
            Tasks.await(FirebaseAppCheck.getInstance().getAppCheckToken(true), 30, TimeUnit.SECONDS)
        } catch (_: Exception) {
            fail("App Check exchange failed. Check this installation's debug-token registration, project setup and network. Token values are intentionally omitted.")
            return
        }
        assertTrue("App Check returned an empty token", result.token.isNotBlank())
        assertTrue("App Check returned an expired token; check the device clock", result.expireTimeMillis > System.currentTimeMillis())
        instrumentation.sendStatus(0, Bundle().apply {
            putBoolean("firebase_app_initialized", true)
            putBoolean("appcheck_token_exchange_verified", true)
            putBoolean("gemini_called", false)
            putBoolean("firebase_ai_logic_enforcement_verified", false)
            putLong("appcheck_elapsed_ms", (System.nanoTime() - started) / 1_000_000)
        })
    }
}
