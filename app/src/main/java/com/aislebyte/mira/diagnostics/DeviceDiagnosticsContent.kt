package com.aislebyte.mira.diagnostics

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.aislebyte.core.Availability
import com.aislebyte.core.Language
import com.aislebyte.core.PrivateDialogueEngine
import com.aislebyte.mira.ui.MiraCopy
import com.aislebyte.mira.ui.MiraPalette
import com.aislebyte.mira.voice.AndroidLocalSpeechInput
import com.aislebyte.mira.voice.AndroidLocalSpeechOutput
import com.aislebyte.mira.voice.AndroidMicrophoneAccess
import com.aislebyte.mira.voice.VoiceOutputEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

@Composable
internal fun DeviceDiagnosticsContent(ko: Boolean, engine: PrivateDialogueEngine) {
    val t = MiraCopy(ko)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var working by remember { mutableStateOf(false) }
    var readiness by remember(engine) { mutableStateOf<Availability?>(null) }
    var responses by remember(engine) { mutableStateOf(emptyMap<Language, AiProbeResult>()) }
    var microphone by remember(context) { mutableStateOf<MicrophoneAccess?>(null) }
    var recognizer by remember(context) { mutableStateOf<Boolean?>(null) }
    var models by remember(context) { mutableStateOf(emptyMap<Language, RecognitionModel>()) }
    var voices by remember(context) { mutableStateOf(emptyMap<Language, Boolean>()) }
    var playback by remember(context) { mutableStateOf(emptyMap<Language, PlaybackResult>()) }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { job?.cancel() }

    // Leaving this page also cancels the composition scope and closes any active speech adapter.
    fun runCheck(check: suspend () -> Unit) {
        if (working) return
        working = true
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                check()
            } finally {
                working = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            t("진단에는 기기 상태와 고정 예문만 사용해요.", "Diagnostics use only device status and fixed samples."),
            style = MaterialTheme.typography.bodyMedium,
            color = MiraPalette.Muted,
        )
        DiagnosticSection(t("온디바이스 AI", "On-device AI")) {
            DiagnosticStatus(t("모델 준비 상태", "Model readiness"), readiness.label(t), "diagnostics_ai_readiness")
            OutlinedButton(
                onClick = { runCheck { readiness = readReadiness(engine) } },
                enabled = !working,
                modifier = Modifier.fillMaxWidth().testTag("diagnostics_ai_check"),
            ) { Text(t("모델 상태 확인", "Check model readiness")) }
            Text(
                t("한국어와 영어 예문으로 기기에서 응답을 생성할 수 있는지 확인해요.",
                    "Check that this device can generate responses to Korean and English sample prompts."),
                style = MaterialTheme.typography.bodySmall,
                color = MiraPalette.Muted,
            )
            for (language in Language.entries) {
                DiagnosticStatus(
                    language.label(t),
                    responses[language].label(t),
                    "diagnostics_ai_" + language.tagSuffix,
                )
            }
            Button(
                onClick = {
                    runCheck {
                        responses = emptyMap()
                        val current = readReadiness(engine)
                        readiness = current
                        for (language in Language.entries) {
                            val result = when (current) {
                                Availability.AVAILABLE -> runFixedAiProbe(engine, language)
                                Availability.FAILED -> AiProbeResult.Failed
                                else -> AiProbeResult.Blocked(current)
                            }
                            responses = responses + (language to result)
                        }
                    }
                },
                enabled = !working,
                modifier = Modifier.fillMaxWidth().testTag("diagnostics_ai_run"),
            ) { Text(t("응답 생성 테스트", "Test on-device replies")) }
        }

        DiagnosticSection(t("기기 내 음성 인식", "On-device speech recognition")) {
            Text(
                t("마이크를 켜지 않고 앱 권한과 인식 모델을 확인해요.",
                    "Check app permissions and recognition models with the microphone off."),
                style = MaterialTheme.typography.bodySmall,
                color = MiraPalette.Muted,
            )
            DiagnosticStatus(t("마이크 권한", "Microphone permission"), microphone.label(t), "diagnostics_mic")
            DiagnosticStatus(
                t("기기 내 인식 서비스", "On-device recognition service"),
                when (recognizer) {
                    true -> t("사용 가능", "Available")
                    false -> t("사용할 수 없음", "Unavailable")
                    null -> t("확인 전", "Not checked")
                },
                "diagnostics_stt_service",
            )
            for (language in Language.entries) {
                DiagnosticStatus(
                    language.label(t),
                    models[language].label(t),
                    "diagnostics_stt_" + language.tagSuffix,
                )
            }
            OutlinedButton(
                onClick = {
                    runCheck {
                        microphone = readMicrophoneAccess(context)
                        val input = AndroidLocalSpeechInput(context)
                        try {
                            models = emptyMap()
                            val available = input.serviceAvailable()
                            recognizer = available
                            for (language in Language.entries) {
                                val model = when {
                                    !available -> RecognitionModel.NoService
                                    Build.VERSION.SDK_INT < 33 -> RecognitionModel.AndroidVersionLimit
                                    input.supports(language) -> RecognitionModel.Installed
                                    else -> RecognitionModel.Unconfirmed
                                }
                                models = models + (language to model)
                            }
                        } finally {
                            input.close()
                        }
                    }
                },
                enabled = !working,
                modifier = Modifier.fillMaxWidth().testTag("diagnostics_speech_check"),
            ) { Text(t("인식 모델 확인", "Check recognition models")) }
        }

        DiagnosticSection(t("오프라인 음성 읽기", "Offline text-to-speech")) {
            for (language in Language.entries) {
                DiagnosticStatus(
                    language.label(t),
                    when (voices[language]) {
                        true -> t("설치된 오프라인 음성 확인", "Installed offline voice verified")
                        false -> t("오프라인 음성을 확인할 수 없음", "Offline voice unconfirmed")
                        null -> t("확인 전", "Not checked")
                    },
                    "diagnostics_tts_" + language.tagSuffix,
                )
            }
            OutlinedButton(
                onClick = {
                    runCheck {
                        voices = emptyMap()
                        val output = AndroidLocalSpeechOutput(context)
                        try {
                            for (language in Language.entries) {
                                val ready = output.prepare(language)
                                voices = voices + (language to ready)
                            }
                        } finally {
                            output.close()
                        }
                    }
                },
                enabled = !working,
                modifier = Modifier.fillMaxWidth().testTag("diagnostics_tts_check"),
            ) { Text(t("오프라인 음성 확인", "Check offline voices")) }
            for (language in Language.entries) {
                val label = when (language) {
                    Language.KO -> t("한국어 샘플 듣기", "Play Korean sample")
                    Language.EN -> t("영어 샘플 듣기", "Play English sample")
                }
                OutlinedButton(
                    onClick = {
                        runCheck {
                            playback = playback - language
                            val output = AndroidLocalSpeechOutput(context)
                            try {
                                val ready = output.prepare(language)
                                voices = voices + (language to ready)
                                val result = if (ready) playFixedSample(output, language) else PlaybackResult.Failed
                                playback = playback + (language to result)
                            } finally {
                                output.close()
                            }
                        }
                    },
                    enabled = !working && voices[language] == true,
                    modifier = Modifier.fillMaxWidth().testTag("diagnostics_tts_play_" + language.tagSuffix),
                ) { Text(label) }
                playback[language]?.let { result ->
                    val status = when (result) {
                        PlaybackResult.Completed -> t("Android에서 재생 완료를 보고했어요.", "Android reported playback complete.")
                        PlaybackResult.Failed -> t("샘플을 재생하지 못했어요.", "Sample playback failed.")
                        PlaybackResult.TimedOut -> t("재생 완료를 확인하는 시간이 지났어요.", "Playback completion timed out.")
                    }
                    Text(
                        status,
                        Modifier.testTag("diagnostics_tts_play_result_" + language.tagSuffix)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodySmall,
                        color = MiraPalette.Muted,
                    )
                }
            }
        }

        if (working) {
            Text(
                t("진단 중…", "Checking…"),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(
                onClick = { job?.cancel() },
                modifier = Modifier.fillMaxWidth().testTag("diagnostics_stop"),
            ) { Text(t("진단 중단", "Stop diagnostics")) }
        }
    }
}

@Composable
private fun DiagnosticSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MiraPalette.Panel, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun DiagnosticStatus(label: String, status: String, tag: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(
            status,
            Modifier.testTag(tag).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = MiraPalette.Muted,
        )
    }
}

private suspend fun readReadiness(engine: PrivateDialogueEngine): Availability = try {
    withTimeoutOrNull(10_000) { engine.status() } ?: Availability.FAILED
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    Availability.FAILED
}

private suspend fun playFixedSample(output: AndroidLocalSpeechOutput, language: Language): PlaybackResult {
    val sample = when (language) {
        Language.KO -> "안녕하세요. 미라의 오프라인 음성 샘플입니다."
        Language.EN -> "Hello. This is Mira's offline voice sample."
    }
    val completed = withTimeoutOrNull(15_000) {
        suspendCancellableCoroutine<Boolean> { continuation ->
            val accepted = output.speak(sample, "diagnostics") { event ->
                if (continuation.isActive) {
                    when (event) {
                        VoiceOutputEvent.Finished -> continuation.resume(true)
                        VoiceOutputEvent.Failed -> continuation.resume(false)
                        else -> Unit
                    }
                }
            }
            if (!accepted && continuation.isActive) continuation.resume(false)
        }
    }
    return when (completed) {
        true -> PlaybackResult.Completed
        false -> PlaybackResult.Failed
        null -> PlaybackResult.TimedOut
    }
}

private enum class PlaybackResult { Completed, Failed, TimedOut }
private enum class MicrophoneAccess { NoAppPermission, BlockedByPolicy, AllowedByPolicy }
private enum class RecognitionModel { NoService, AndroidVersionLimit, Installed, Unconfirmed }

private fun readMicrophoneAccess(context: Context): MicrophoneAccess = when {
    !AndroidMicrophoneAccess.runtimeGranted(context) -> MicrophoneAccess.NoAppPermission
    !AndroidMicrophoneAccess.canRecord(context) -> MicrophoneAccess.BlockedByPolicy
    else -> MicrophoneAccess.AllowedByPolicy
}

private val Language.tagSuffix get() = if (this == Language.KO) "ko" else "en"

private fun Language.label(t: MiraCopy) = when (this) {
    Language.KO -> t("한국어", "Korean")
    Language.EN -> t("영어", "English")
}

private fun Availability?.label(t: MiraCopy) = when (this) {
    Availability.AVAILABLE -> t("모델 준비됨", "Model ready")
    Availability.UNAVAILABLE -> t("이 기기에서 모델을 사용할 수 없음", "Model unavailable on this device")
    Availability.DOWNLOADABLE -> t("모델 다운로드 필요", "Model download required")
    Availability.DOWNLOADING -> t("모델 다운로드 중", "Model download in progress")
    Availability.NOT_CONFIGURED -> t("앱의 모델 연결 설정 필요", "App model setup required")
    Availability.FAILED -> t("모델 상태 조회 실패", "Could not check model readiness")
    null -> t("확인 전", "Not checked")
}

private fun AiProbeResult?.label(t: MiraCopy) = when (this) {
    AiProbeResult.Generated -> t("기기 내 응답 생성 확인", "On-device reply generated")
    AiProbeResult.Failed -> t("응답 생성 실패", "Reply generation failed")
    AiProbeResult.TimedOut -> t("응답 대기 시간 초과", "Reply generation timed out")
    AiProbeResult.UnexpectedProvider -> t("기기 내 응답을 확인할 수 없음", "On-device generation unconfirmed")
    is AiProbeResult.Blocked -> availability.label(t)
    null -> t("테스트 전", "Not tested")
}

private fun MicrophoneAccess?.label(t: MiraCopy) = when (this) {
    MicrophoneAccess.NoAppPermission -> t("앱 마이크 권한 없음", "App microphone permission denied")
    MicrophoneAccess.BlockedByPolicy -> t("앱 권한 있음 · Android 접근 정책에서 제한", "App permission granted · Android access restricted")
    MicrophoneAccess.AllowedByPolicy -> t("앱 권한 및 Android 접근 정책 허용", "App permission and Android access policy allow recording")
    null -> t("확인 전", "Not checked")
}

private fun RecognitionModel?.label(t: MiraCopy) = when (this) {
    RecognitionModel.NoService -> t("기기 내 인식 서비스 없음", "On-device recognizer unavailable")
    RecognitionModel.AndroidVersionLimit -> t("이 Android 버전에서 언어 설치 상태를 조회할 수 없음", "This Android version cannot check installed languages")
    RecognitionModel.Installed -> t("기기 내 인식 모델 설치 확인", "Installed on-device recognition model verified")
    RecognitionModel.Unconfirmed -> t("기기 내 인식 모델 설치 미확인", "On-device recognition model installation unconfirmed")
    null -> t("확인 전", "Not checked")
}
