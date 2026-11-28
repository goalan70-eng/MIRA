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
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(color = MiraPalette.Elevated, shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(when {
                    !state.loaded -> t("저장소 확인이 필요해요", "Storage needs attention")
                    state.demo -> t("스크립트 데모 · 실제 AI 추론 아님", "Scripted demo · no AI inference")
                    else -> availabilityLabel(availability, t)
                }, Modifier.testTag("connection_inference_status"), style = MaterialTheme.typography.titleSmall)
                Text(when {
                    !state.loaded -> t("채팅 화면에서 저장소를 다시 열어 주세요.", "Reopen storage from the chat screen.")
                    state.demo -> t("데이터 관리 기능은 사용할 수 있지만, 데모 답변은 고정 대사예요.", "Data management works, but demo replies are scripted.")
                    availability != Availability.AVAILABLE -> t("데이터 활용 설정과 별개로 기기 AI가 준비되어야 실제 AI 대화를 할 수 있어요.", "Your on-device AI must be ready for real AI conversations, independently of data settings.")
                    else -> t("현재 대화와 허용한 기억을 기기 안에서 처리해요. 활용 전 동의와 출처를 다시 확인해요.", "Conversation and approved memories stay on-device. Consent and sources are checked before use.")
                }, style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                TextButton(onClick = refreshAi, enabled = state.loaded && !state.busy && !checkingAi,
                    modifier = Modifier.fillMaxWidth().testTag("data_refresh_ai")) {
                    Text(if (checkingAi) t("기기 AI 확인 중…", "Checking on-device AI…") else t("기기 AI 상태 다시 확인", "Recheck on-device AI"))
                }
            }
        }
        DataConnectionCard(t("내 대화와 기억", "Conversation & memories"), when {
            !state.loaded -> t("확인 대기", "Waiting for storage")
            !c.history -> t("대화 저장 꺼짐", "Chat saving off")
            !c.memory -> t("기억 저장 꺼짐", "Memory saving off")
            !c.recall -> t("대화 속 회상 꺼짐", "Recall off")
            else -> t("대화 속 회상 켜짐", "Recall on")
        }, "connection_memory_status") {
            if (state.loaded) Text(t.memoryCount(state.data.memories.size), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            Text(t("현재 대화의 최근 문맥은 기기 안에서 유지해요. 직접 고른 기억은 회상을 허용한 경우 관련 질문에 사용해요.", "Recent context stays on-device. Memories you choose are used for relevant questions only when recall is allowed."), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = openMemories, modifier = Modifier.fillMaxWidth().testTag("data_manage_memories")) { Text(t("기억 살펴보기", "Review memories")) }
            TextButton(onClick = openPrivacy, modifier = Modifier.fillMaxWidth().testTag("data_privacy_settings")) { Text(t("저장·회상 설정", "Storage & recall settings")) }
        }
        DataConnectionCard(t("다른 AI 앱 사용정보", "Other AI app usage"), when {
            !state.loaded -> t("확인 대기", "Waiting for storage")
            !c.appUsage -> t("앱 동의 꺼짐", "App consent off")
            !state.usageAccess -> t("Android 사용정보 접근 필요", "Android usage access needed")
            else -> t("Android 사용정보 접근 확인됨", "Android usage access confirmed")
        }, "connection_usage_status") {
            Text(t("동의한 사용시간 집계는 조건을 충족할 때 글리치 연출에만 사용해요. 다른 앱의 대화 내용은 읽지 않아요. 실제 사용 전 접근 권한을 다시 확인해요.", "Approved usage totals are used only for eligible visual glitches. Other apps' conversations are not read. Access is checked again before use."), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = openUsage, modifier = Modifier.fillMaxWidth().testTag("data_manage_usage")) { Text(t("사용정보 설정", "Usage settings")) }
        }
        DataConnectionCard(t("음성 입력", "Voice input"), if (voiceEnabled) t("이번 실행에서 켜짐", "On for this session") else t("이번 실행에서 꺼짐", "Off for this session"), "connection_voice_status") {
            Text(t("직접 시작할 때만 마이크를 사용해요. 인식 결과를 확인해 입력창으로 가져온 뒤 직접 전송할 수 있어요. 녹음 파일은 저장하지 않아요.", "The microphone starts only on your action. Review recognized text, bring it into the draft, then send it yourself. Audio files are not saved."), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = openVoice, modifier = Modifier.fillMaxWidth().testTag("data_manage_voice")) { Text(t("음성 설정", "Voice settings")) }
        }
        Text(t("개인 대화·기억·음성과 가져온 사진은 기기에서 처리해요. 클라우드 서사는 별도 동의 후 허용된 추상 게임 상태만 사용해요.", "Private chat, memories, speech, and imported photos are processed on this device. With separate consent, cloud story uses only allowlisted abstract game state."),
            style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
    }
}

@Composable
private fun DataConnectionCard(title: String, status: String, statusTag: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MiraPalette.Panel, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(status, Modifier.testTag(statusTag), style = MaterialTheme.typography.bodyMedium, color = MiraPalette.Sage)
            content()
        }
    }
}
