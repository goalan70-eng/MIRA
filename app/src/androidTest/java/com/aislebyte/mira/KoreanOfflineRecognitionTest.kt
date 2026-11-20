package com.aislebyte.mira

import android.Manifest
import android.content.Intent
import android.media.AudioFormat
import android.os.*
import android.provider.Settings
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.voice.OfflineVoiceDescriptor
import com.aislebyte.mira.voice.OfflineVoicePolicy
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.util.Locale
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Known synthetic Korean PCM -> real on-device recognition, entirely on an isolated test AVD.
 * No raw-audio file, cloud inference, private text, or host microphone input is used.
 * This is not an acoustic microphone test or a production audio-source injection feature.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class KoreanOfflineRecognitionTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val phrase = "안녕하세요 오늘 날씨가 좋습니다"
    private data class Audio(val pcm: ByteArray, val rate: Int, val encoding: Int, val channels: Int)

    @Test fun recognizesKnownKoreanOfflineSynthesisThroughAudioPipe() {
        assumeTrue("Explicit synthetic-audio test only", InstrumentationRegistry.getArguments().getString("verifyKoreanSpeech") == "true")
        assumeTrue("Run only on the isolated -no-audio AVD", Build.HARDWARE in listOf("ranchu", "goldfish"))
        assertEquals(1, Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0))
        ActivityScenario.launch(MainActivity::class.java).use {
            // The temporary test APK is uninstalled by connectedAndroidTest afterwards.
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
            runBlocking {
                val audio = synthesizePublicFixture()
                try {
                    instrumentation.sendStatus(0, Bundle().apply {
                        putInt("ko_stt_fixture_pcm_bytes", audio.pcm.size)
                        putInt("ko_stt_fixture_sample_rate", audio.rate)
                        putInt("ko_stt_fixture_channels", audio.channels)
                    })
                    val text = recognize(audio)
                    fun normalize(s: String) = s.filter { it in '\uAC00'..'\uD7A3' }
                    assertEquals("Actual recognizer must recover the known Korean fixture", normalize(phrase), normalize(text))
                    instrumentation.sendStatus(0, Bundle().apply {
                        putBoolean("ko_stt_real_recognition", true)
                        putBoolean("ko_stt_fixture_exact_hangul_match", true)
                        putString("ko_stt_audio_origin", "known offline TTS fixture via ParcelFileDescriptor")
                        putInt("ko_stt_fixture_pcm_bytes", audio.pcm.size)
                        putInt("ko_stt_fixture_sample_rate", audio.rate)
                        putInt("ko_stt_fixture_channels", audio.channels)
                        putBoolean("ko_stt_host_microphone_used", false)
                        putBoolean("ko_stt_gemini_called", false)
                    })
                } finally { audio.pcm.fill(0) }
            }
        }
    }

    private suspend fun synthesizePublicFixture(): Audio = withContext(Dispatchers.Main) {
        val main = Handler(Looper.getMainLooper())
        val initialized = CompletableDeferred<Boolean>()
        val result = CompletableDeferred<Audio>()
        val bytes = ByteArrayOutputStream()
        val lock = Any()
        var rate = 0; var encoding = 0; var channels = 0
        var tts: TextToSpeech? = null
        try {
            tts = TextToSpeech(context) { status -> main.post { initialized.complete(status == TextToSpeech.SUCCESS) } }
            assertTrue(withTimeout(10_000) { initialized.await() })
            val voices = tts.voices.orEmpty()
            val selected = OfflineVoicePolicy.select(voices.map { v -> OfflineVoiceDescriptor(v.name, v.locale,
                v.isNetworkConnectionRequired, !v.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) }, Locale.KOREA)
            assertNotNull("Install Korean offline TTS first", selected)
            val voice = voices.first { it.name == selected!!.name && it.locale == selected.locale }
            assertEquals(TextToSpeech.SUCCESS, tts.setVoice(voice))
            assertFalse(tts.voice.isNetworkConnectionRequired)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onBeginSynthesis(id: String?, sampleRateInHz: Int, audioFormat: Int, channelCount: Int) {
                    synchronized(lock) { rate = sampleRateInHz; encoding = audioFormat; channels = channelCount }
                }
                override fun onAudioAvailable(id: String?, audio: ByteArray?) {
                    if (audio != null) synchronized(lock) {
                        if (bytes.size() + audio.size > 2_000_000) result.completeExceptionally(IllegalStateException("Synthetic audio bound exceeded"))
                        else bytes.write(audio)
                    }
                }
                override fun onDone(id: String?) { synchronized(lock) { result.complete(Audio(bytes.toByteArray(), rate, encoding, channels)) } }
                @Deprecated("Legacy Android callback")
                override fun onError(id: String?) { result.completeExceptionally(IllegalStateException("Synthetic fixture synthesis failed")) }
                override fun onError(id: String?, errorCode: Int) { result.completeExceptionally(IllegalStateException("Synthetic fixture error:$errorCode")) }
            })
            assertEquals(TextToSpeech.SUCCESS, tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, Bundle(), "public-korean-fixture"))
            val audio = withTimeout(20_000) { result.await() }
            assertTrue(audio.pcm.isNotEmpty()); assertTrue(audio.rate > 0)
            assertEquals(AudioFormat.ENCODING_PCM_16BIT, audio.encoding)
            assertEquals(1, audio.channels)
            audio
        } finally { tts?.stop(); tts?.shutdown(); bytes.reset() }
    }

    private suspend fun recognize(audio: Audio): String = withContext(Dispatchers.Main) {
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        val pipe = ParcelFileDescriptor.createPipe()
        val result = CompletableDeferred<String>()
        val segments = mutableListOf<String>()
        var writer: Job? = null
        try {
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(results: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onError(error: Int) { result.completeExceptionally(IllegalStateException("On-device Korean recognition error:$error")) }
                override fun onResults(results: Bundle?) {
                    val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    instrumentation.sendStatus(0, Bundle().apply {
                        putString("ko_stt_result_keys", results?.keySet()?.joinToString(","))
                        putInt("ko_stt_hypotheses", texts.size)
                        // Only this fixed, synthetic fixture is ever recognized by this opt-in AVD test.
                        putString("ko_stt_fixture_observed_text", texts.firstOrNull().orEmpty())
                    })
                    texts.firstOrNull()?.takeIf { it.isNotBlank() }?.let { result.complete(it) }
                }
                override fun onSegmentResults(segmentResults: Bundle) {
                    segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        ?.takeIf { it.isNotBlank() }?.let(segments::add)
                }
                override fun onEndOfSegmentedSession() {
                    instrumentation.sendStatus(0, Bundle().apply { putInt("ko_stt_final_segments", segments.size) })
                    result.complete(segments.joinToString(" "))
                }
            })
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
                // External PCM uses the documented segmented delivery contract. On this
                // service a non-segmented external session otherwise ends with an empty bundle.
                putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, audio.encoding)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, audio.channels)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, audio.rate)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            recognizer.startListening(request)
            writer = launch(Dispatchers.IO) {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { out ->
                        val chunkSize = audio.rate * audio.channels * 2 / 10
                        val padded = ByteArray(chunkSize * 8) + audio.pcm + ByteArray(chunkSize * 12)
                        try {
                            var index = 0
                            while (index < padded.size && isActive) {
                                val count = minOf(chunkSize, padded.size - index)
                                out.write(padded, index, count); out.flush(); index += count; delay(100)
                            }
                        } finally { padded.fill(0) }
                    }
                } catch (e: Exception) { if (!result.isCompleted) result.completeExceptionally(e) }
            }
            withTimeout(30_000) { result.await() }
        } finally {
            recognizer.cancel(); recognizer.destroy()
            runCatching { pipe[0].close() }; runCatching { pipe[1].close() }
            writer?.cancelAndJoin()
        }
    }
}
