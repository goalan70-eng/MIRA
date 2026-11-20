package com.aislebyte.mira

import android.content.Context
import android.content.ContextWrapper
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.SpeechRecognizer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.Language
import com.aislebyte.mira.voice.AndroidLocalSpeechInput
import com.aislebyte.mira.voice.AndroidMicrophoneAccess
import com.aislebyte.mira.voice.VoiceInputEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Probes public capability metadata only. No test grants microphone access or starts capture. */
@RunWith(AndroidJUnit4::class)
class LocalSttPlatformTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun reportsActualOnDeviceServiceAndInstalledLanguageReadiness() = runBlocking {
        withContext(Dispatchers.Main) {
            val input = AndroidLocalSpeechInput(context)
            try {
                val actualService = SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
                assertEquals(actualService, input.serviceAvailable())
                val korean = input.supports(Language.KO)
                val english = input.supports(Language.EN)
                if (!actualService) {
                    assertFalse(korean)
                    assertFalse(english)
                }
                instrumentation.sendStatus(0, Bundle().apply {
                    putBoolean("stt_on_device_service", actualService)
                    putBoolean("stt_ko_ready", korean)
                    putBoolean("stt_en_ready", english)
                    putInt("stt_sdk", Build.VERSION.SDK_INT)
                    putString("stt_readiness_scope", if (Build.VERSION.SDK_INT >= 33) "installed_language" else "service_only")
                    putBoolean("stt_microphone_capture_attempted", false)
                })
            } finally {
                input.close()
            }
            assertFalse(input.serviceAvailable())
            assertFalse(input.supports(Language.KO))
        }
    }

    @Test fun deniedPermissionCannotStartListeningOrEmitTranscript() = runBlocking {
        withContext(Dispatchers.Main) {
            // A denied context verifies the guard without changing any device permission or setting.
            val deniedContext = object : ContextWrapper(context) {
                override fun getApplicationContext(): Context = this
                override fun checkPermission(permission: String, pid: Int, uid: Int): Int =
                    if (permission == Manifest.permission.RECORD_AUDIO) PackageManager.PERMISSION_DENIED
                    else super.checkPermission(permission, pid, uid)
            }
            assertFalse(AndroidMicrophoneAccess.runtimeGranted(deniedContext))
            assertFalse(AndroidMicrophoneAccess.canRecord(deniedContext))
            val events = mutableListOf<VoiceInputEvent>()
            val input = AndroidLocalSpeechInput(deniedContext)
            try {
                assertFalse(input.start(Language.KO, events::add))
                assertFalse(input.start(Language.EN, events::add))
                input.cancel()
                assertTrue(events.isEmpty())
            } finally {
                input.close()
            }
        }
    }
}
