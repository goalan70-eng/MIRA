package com.aislebyte.mira

import android.content.Intent
import android.os.Bundle
import android.speech.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit test-device administration, never invoked by production voice code.
 * A completed probe is NOT evidence that a requested download succeeded.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class KoreanSpeechModelSetupTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val intent get() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
    }

    @Test fun explicitlyRequestKoreanOnDeviceModelAndReportInstalledState() = runBlocking {
        assumeTrue("Requires an explicitly authorized isolated-device download",
            InstrumentationRegistry.getArguments().getString("installKoreanSpeech") == "true")
        withContext(Dispatchers.Main) {
            assertTrue(SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            try {
                suspend fun probe(prefix: String): Boolean {
                    val answer = CompletableDeferred<Boolean>()
                    recognizer.checkRecognitionSupport(intent, context.mainExecutor, object : RecognitionSupportCallback {
                        override fun onSupportResult(s: RecognitionSupport) {
                            val installed = s.installedOnDeviceLanguages.any { it.equals("ko-KR", true) }
                            instrumentation.sendStatus(0, Bundle().apply {
                                putBoolean("${prefix}_ko_installed", installed)
                                putString("${prefix}_installed_languages", s.installedOnDeviceLanguages.joinToString(","))
                                putString("${prefix}_pending_languages", s.pendingOnDeviceLanguages.joinToString(","))
                                putString("${prefix}_supported_local_languages", s.supportedOnDeviceLanguages.joinToString(","))
                            })
                            answer.complete(installed)
                        }
                        override fun onError(error: Int) {
                            instrumentation.sendStatus(0, Bundle().apply { putInt("${prefix}_support_error", error) })
                            answer.complete(false)
                        }
                    })
                    return withTimeoutOrNull(5000) { answer.await() } ?: false
                }
                val before = probe("stt_before")
                val download = CompletableDeferred<String>()
                if (!before) {
                    recognizer.triggerModelDownload(intent, context.mainExecutor, object : ModelDownloadListener {
                        override fun onProgress(completedPercent: Int) {
                            instrumentation.sendStatus(0, Bundle().apply { putInt("stt_download_progress", completedPercent) })
                        }
                        override fun onSuccess() { download.complete("success") }
                        override fun onScheduled() { download.complete("scheduled") }
                        override fun onError(error: Int) { download.complete("error:$error") }
                    })
                } else download.complete("already_installed")
                val result = withTimeoutOrNull(60_000) { download.await() } ?: "timeout"
                instrumentation.sendStatus(0, Bundle().apply { putString("stt_download_result", result) })
                var installed = probe("stt_after")
                // Scheduled work may complete later; bounded polling verifies actual installation.
                if (!installed && result in listOf("scheduled", "timeout", "success")) repeat(6) {
                    if (!installed) { delay(5000); installed = probe("stt_poll_$it") }
                }
                instrumentation.sendStatus(0, Bundle().apply {
                    putBoolean("stt_final_ko_installed", installed)
                    putBoolean("stt_capture_attempted", false)
                    putBoolean("stt_model_download_attempted", !before)
                })
            } finally { recognizer.destroy() }
        }
    }
}
