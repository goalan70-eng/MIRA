package com.aislebyte.mira.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aislebyte.mira.MiraViewModel
import com.aislebyte.mira.voice.*

internal val LocalSpeechOpening = staticCompositionLocalOf { 0f }

@Composable
internal fun VoicePanel(vm: MiraViewModel, voice: VoiceState, ko: Boolean, blocked: Boolean, currentDraft: String, draft: (String) -> Unit, inSettings: Boolean = false, close: () -> Unit) {
    LaunchedEffect(vm) { vm.ensureVoiceReadiness() }
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshVoice() }
    VoiceControls(voice, ko, blocked, vm::setVoiceEnabled, vm::setVoiceAutoRead, vm::refreshVoice, {
        if (AndroidMicrophoneAccess.runtimeGranted(context)) vm.listen()
        else permission.launch(Manifest.permission.RECORD_AUDIO)
    }, vm::stopVoice, { vm.takeVoiceTranscript(currentDraft)?.let(draft) }, close, currentDraft, inSettings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoiceControls(voice: VoiceState, ko: Boolean, blocked: Boolean, enable: (Boolean) -> Unit,
    autoRead: (Boolean) -> Unit, refresh: () -> Unit, listen: () -> Unit, stop: () -> Unit, useDraft: () -> Unit, close: () -> Unit, currentDraft: String = "", inSettings: Boolean = false) {
    val t = MiraCopy(ko)
    val content: @Composable ColumnScope.() -> Unit = {
        VoiceActivityBar(voice.phase, ko, stop, Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            VoiceToggle(t("음성 사용", "Enable voice"), voice.enabled, "voice_enable", true, enable)
            Text(t("인식 및 읽기 언어 · 한국어", "Speech and reading language · English"),
                style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted, modifier = Modifier.testTag("voice_language"))
            Text(t("이번 실행에만 적용돼요. 음성은 기본적으로 꺼져 있어요.", "For this session only. Voice is off by default."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            Text(t("이 기기에서만 음성을 처리해요. 녹음 파일을 저장하거나 클라우드 음성으로 전환하지 않아요.",
                "On-device speech only. No saved audio or cloud fallback."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            HorizontalDivider(color = MiraPalette.Line)
            Text(t("음성 입력", "Voice input"), style = MaterialTheme.typography.titleSmall)
            Text(when {
                !voice.enabled -> t("음성을 켜면 사용 가능한 엔진을 확인해요.", "Enable voice to check installed engines.")
                voice.checking -> t("설치된 기기 내부 엔진 확인 중…", "Checking installed local engines…")
                !voice.sttService -> t("이 기기에 전용 온디바이스 인식 서비스가 없어요.", "No dedicated on-device recognition service is available.")
                !voice.microphoneGranted -> t("시작 버튼에서 마이크 권한을 요청해요. 허용 후 시작을 다시 눌러 주세요.", "Start requests microphone permission. After granting it, press Start again.")
                !voice.sttReady -> t("선택한 언어의 로컬 인식 모델이 준비되지 않았어요.", "The selected language's local recognition model is not ready.")
                else -> t("기기 내부 인식 준비됨 · 최대 30초", "Local recognition ready · up to 30 seconds")
            }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("voice_stt_status"))
            if (blocked) Text(t("답변이나 연출이 끝나면 시작할 수 있어요.", "Available when the reply or effect finishes."), style = MaterialTheme.typography.bodySmall)
            Button(onClick = listen, enabled = voice.enabled && !voice.checking && !blocked && voice.sttService && (voice.sttReady || !voice.microphoneGranted) && voice.phase == VoicePhase.IDLE,
                modifier = Modifier.fillMaxWidth().testTag("voice_start")) { Icon(MiraIcons.Mic, null); Spacer(Modifier.width(8.dp)); Text(t("음성 입력 시작", "Start voice input")) }
            if (voice.phase == VoicePhase.IDLE) Text(voiceNotice(voice.notice, t), modifier = Modifier.testTag("voice_phase"), style = MaterialTheme.typography.bodySmall)
            voice.transcript?.let {
                val fits = VoiceDraftPolicy.append(currentDraft, it) != null
                Surface(color = MiraPalette.Elevated, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(t("인식한 내용", "Recognized text"), style = MaterialTheme.typography.labelMedium, color = MiraPalette.Muted)
                Text(it, modifier = Modifier.testTag("voice_transcript"))
                Button(onClick = useDraft, enabled = fits && !blocked, modifier = Modifier.fillMaxWidth().testTag("voice_use_draft")) {
                    Text(if (currentDraft.isEmpty()) t("입력창으로 가져오기", "Use in message input") else t("작성 중인 문장에 추가", "Append to your draft"))
                }
                Text(if (fits) t("작성 중인 내용은 유지돼요. 입력창에서 확인한 후 직접 전송해 주세요.", "Your draft is preserved. Review it in the message input, then send it yourself.")
                    else t("합친 내용이 1,000자를 넘어요. 내용을 잘라내거나 초안을 덮어쓰지 않아요.", "The combined text exceeds 1,000 characters. Neither text is truncated or overwritten."),
                    modifier = Modifier.testTag("voice_draft_hint"), style = MaterialTheme.typography.bodySmall)
                }
                }
            }
            HorizontalDivider(color = MiraPalette.Line)
            Text(t("답변 읽어주기", "Read aloud"), style = MaterialTheme.typography.titleSmall)
            Text(when {
                !voice.enabled -> t("음성을 켜면 설치된 목소리를 확인해요.", "Enable voice to check installed voices.")
                voice.checking -> t("설치된 오프라인 목소리 확인 중…", "Checking installed offline voices…")
                voice.ttsReady -> t("설치된 오프라인 목소리 준비됨", "Installed offline voice ready")
                voice.ttsTimedOut -> t("음성 엔진이 아직 응답하지 않았어요. 잠시 뒤 다시 확인해 주세요.", "The voice engine took too long to respond. Try checking again in a moment.")
                else -> t("이 언어로 사용할 수 있는 오프라인 목소리를 확인하지 못했어요. 시스템 음성 설정에서 확인해 주세요.", "No offline voice was confirmed for this language. Check your system speech settings.")
            }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("voice_tts_status"))
            VoiceToggle(t("새 답변 자동 읽기", "Read new replies automatically"), voice.autoRead, "voice_auto_read", voice.enabled, autoRead)
            Text(t("이후 새로 받는 답변만 읽어요. 지난 대화와 공포 연출은 자동으로 읽지 않아요.", "Reads future replies only. Restored history and horror effects are never read automatically."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            Text(t("답변 옆 스피커로 원문을 읽을 수도 있어요. 기본 아바타의 입은 재생에 맞춰 간단히 움직이며, 생성 이미지는 테두리로 표시해요.", "Use the speaker beside a reply to read its original text. Mouth motion approximates playback on the default avatar; generated portraits use a border."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            OutlinedButton(onClick = refresh, enabled = voice.enabled && !voice.checking && voice.phase == VoicePhase.IDLE && !blocked,
                modifier = Modifier.fillMaxWidth().testTag("voice_refresh")) { Text(t("기기 내부 엔진 다시 확인", "Check local engines again")) }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (inSettings) {
        Column(Modifier.fillMaxSize().padding(top = 8.dp), content = content)
    } else {
        ModalBottomSheet(sheetGesturesEnabled = false, onDismissRequest = { stop(); close() },
            containerColor = MiraPalette.Panel, contentColor = MiraPalette.Text,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), dragHandle = null) {
            Column(Modifier.fillMaxHeight(.92f)) {
                PanelHeader(t("음성 대화", "Voice chat"), "voice_close", t) { stop(); close() }
                content()
            }
        }
    }
}

@Composable
private fun VoiceToggle(label: String, checked: Boolean, tag: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f)); Switch(checked, change, enabled = enabled, modifier = Modifier.testTag(tag))
    }
}

@Composable
internal fun VoiceActivityBar(phase: VoicePhase, ko: Boolean, stop: () -> Unit, modifier: Modifier = Modifier,
    stopTag: String = "voice_stop", phaseTag: String = "voice_phase") {
    if (phase == VoicePhase.IDLE) return
    val t = MiraCopy(ko)
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MiraPalette.Elevated) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (phase == VoicePhase.LISTENING || phase == VoicePhase.RECOGNIZING) MiraIcons.Mic else MiraIcons.Speaker,
                null, tint = MiraPalette.Sage, modifier = Modifier.size(18.dp))
            Text(when (phase) {
                VoicePhase.LISTENING -> t("듣고 있어요…", "Listening…")
                VoicePhase.RECOGNIZING -> t("발언을 정리하고 있어요…", "Recognizing…")
                VoicePhase.SPEECH_PENDING -> t("음성을 준비하고 있어요…", "Preparing speech…")
                else -> t("MIRA가 읽고 있어요", "MIRA is reading aloud")
            }, Modifier.weight(1f).testTag(phaseTag), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = stop, modifier = Modifier.testTag(stopTag)) { Text(t("음성 중지", "Stop voice")) }
        }
    }
}

private fun voiceNotice(notice: VoiceNotice, t: MiraCopy): String = when (notice) {
    VoiceNotice.PERMISSION_REQUIRED -> t("마이크 권한이 필요해요.", "Microphone permission is required.")
    VoiceNotice.UNAVAILABLE -> t("기기 내부 엔진이 준비되지 않았어요.", "The local engine is not ready.")
    VoiceNotice.STALE -> t("대화 상태가 바뀌어 음성을 중단했어요.", "Voice stopped because conversation state changed.")
    VoiceNotice.FAILED -> t("음성 처리를 마치지 못했어요. 다시 시도해 주세요.", "Speech could not finish. Please try again.")
    VoiceNotice.TOO_LONG -> t("길이 제한을 초과했어요. 텍스트로 이용해 주세요.", "The length limit was exceeded. Please use text.")
    VoiceNotice.TIMED_OUT -> t("시간 제한으로 음성을 중단했어요.", "Voice stopped at the time limit.")
    VoiceNotice.STOPPED -> t("음성을 중단했어요.", "Voice stopped.")
    else -> t("직접 시작할 때만 마이크를 사용해요.", "The microphone is used only when you press Start.")
}

