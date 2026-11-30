package com.aislebyte.mira.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aislebyte.core.*

/** Presents existing app state only. Opening this view never reads another data source. */
@Composable
internal fun DataConnectionsContent(state: ChatState, availability: Availability, voiceEnabled: Boolean, checkingAi: Boolean, refreshAi: () -> Unit,
    openMemories: () -> Unit, openPrivacy: () -> Unit, openUsage: () -> Unit, openVoice: () -> Unit) {
    val t = MiraCopy(state.data.language == Language.KO)
    val c = state.data.consent
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(color = MiraPalette.Elevated, shape = MaterialTheme.shapes.medium) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(when {
                    !state.loaded -> t("저장소 확인이 필요해요", "Storage needs attention")
                    state.demo -> t("스크립트 데모 · 실제 AI 추론 아님", "Scripted demo · no AI inference")
                    else -> availabilityLabel(availability, t)
                }, Modifier.testTag("connection_inference_status"), style = MaterialTheme.typography.titleSmall)
                Text(when {
                    !state.loaded -> t("채팅 화면에서 저장소를 다시 열어 주세요.", "Reopen storage from the chat screen.")
                    state.demo -> t("데모 답변은 고정 대사예요.", "Demo replies are scripted.")
                    availability != Availability.AVAILABLE -> t("실제 AI 대화에는 기기 AI 준비가 필요해요.", "On-device AI must be ready for real replies.")
                    else -> t("대화·기억·음성과 내 사진은 휴대폰에 남아요. 클라우드 기능은 허용한 내용만 보내요.", "Chats, memories, voice and your photos stay on your phone. Cloud features send only what you approve.")
                }, style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                TextButton(onClick = refreshAi, enabled = state.loaded && !state.busy && !checkingAi,
                    modifier = Modifier.fillMaxWidth().testTag("data_refresh_ai")) {
                    Text(if (checkingAi) t("기기 AI 확인 중…", "Checking on-device AI…") else t("기기 AI 상태 다시 확인", "Recheck on-device AI"))
                }
            }
        }
        DataConnectionCard(t("내 대화와 기억", "Chat & memories"), when {
            !state.loaded -> t("확인 대기", "Waiting for storage")
            !c.history -> t("대화 저장 꺼짐", "Chat saving off")
            !c.memory -> t("기억 저장 꺼짐", "Memory saving off")
            !c.recall -> t("대화 속 회상 꺼짐", "Recall off")
            else -> t("대화 속 회상 켜짐", "Recall on")
        }, "connection_memory_status") {
            if (state.loaded) Text(t.memoryCount(state.data.memories.size), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            Text(t("직접 고른 기억만 기기에서 회상해요.", "Only approved memories are recalled on device."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = openMemories, modifier = Modifier.weight(1f).testTag("data_manage_memories")) { Text(t("기억 살펴보기", "Memories")) }
                TextButton(onClick = openPrivacy, modifier = Modifier.weight(1f).testTag("data_privacy_settings")) { Text(t("저장·회상 설정", "Storage")) }
            }
        }
        DataConnectionCard(t("다른 AI 앱 사용정보", "Other AI app usage"), when {
            !state.loaded -> t("확인 대기", "Waiting for storage")
            !c.appUsage -> t("앱 동의 꺼짐", "App consent off")
            !state.usageAccess -> t("Android 사용정보 접근 필요", "Android usage access needed")
            else -> t("Android 사용정보 접근 확인됨", "Android usage access confirmed")
        }, "connection_usage_status") {
            Text(t("사용 시간 합계만 글리치 연출에 사용해요.", "Uses only total screen time for glitch effects."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            TextButton(onClick = openUsage, modifier = Modifier.fillMaxWidth().testTag("data_manage_usage")) { Text(t("사용정보 설정", "Usage settings")) }
        }
        DataConnectionCard(t("음성 입력", "Voice input"), if (voiceEnabled) t("이번 실행에서 켜짐", "On for this session") else t("이번 실행에서 꺼짐", "Off for this session"), "connection_voice_status") {
            Text(t("시작할 때만 마이크를 사용하며 녹음은 저장하지 않아요.", "Uses the mic only when you start voice input; never saves audio."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            TextButton(onClick = openVoice, modifier = Modifier.fillMaxWidth().testTag("data_manage_voice")) { Text(t("음성 설정", "Voice settings")) }
        }
    }
}

@Composable
private fun DataConnectionCard(title: String, status: String, statusTag: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MiraPalette.Card,
        shape = MaterialTheme.shapes.medium,
        border = androidx.compose.foundation.BorderStroke(.5.dp, MiraPalette.Line.copy(alpha = .5f)),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(status, Modifier.testTag(statusTag), style = MaterialTheme.typography.bodyMedium, color = MiraPalette.Sage)
            content()
        }
    }
}
