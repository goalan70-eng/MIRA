package com.aislebyte.mira.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aislebyte.core.Availability

@Composable
internal fun ChatAiReadiness(
    availability: Availability,
    checking: Boolean,
    t: MiraCopy,
    download: () -> Unit,
    retry: () -> Unit,
    diagnostics: () -> Unit,
    demo: (() -> Unit)? = null,
    unanswered: Boolean = false,
    replyFailed: Boolean = false,
) {
    if (availability == Availability.AVAILABLE && !replyFailed) return
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("chat_ai_readiness"),
        color = MiraPalette.Panel,
        contentColor = MiraPalette.Text,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column {
            Row(
                Modifier.padding(start = 12.dp, end = 4.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    when {
                        checking -> t("기기 AI 확인 중…", "Checking on-device AI…")
                        replyFailed && availability == Availability.AVAILABLE ->
                            t("기기 AI가 이번 메시지에 답하지 못했어요.", "On-device AI couldn’t answer this message.")
                        else -> availabilityLabel(availability, t)
                    },
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!checking) when (availability) {
                    Availability.DOWNLOADABLE -> TextButton(onClick = download, modifier = Modifier.testTag("chat_ai_download")) {
                        Text(t("다운로드", "Download"))
                    }
                    Availability.FAILED -> TextButton(onClick = retry, modifier = Modifier.testTag("chat_ai_retry")) {
                        Text(t("다시 확인", "Check again"))
                    }
                    Availability.NOT_CONFIGURED, Availability.UNAVAILABLE ->
                        TextButton(onClick = diagnostics, modifier = Modifier.testTag("chat_ai_diagnostics")) {
                            Text(t("진단 열기", "Open diagnostics"))
                        }
                    Availability.DOWNLOADING, Availability.AVAILABLE -> Unit
                }
            }
            if (!checking && demo != null) {
                TextButton(onClick = demo, modifier = Modifier.padding(horizontal = 4.dp).testTag("chat_ai_try_demo")) {
                    Text(if (unanswered) t("예시 답변으로 이 메시지에 답하기", "Try a scripted reply to this message")
                        else t("예시 답변으로 대화해 보기", "Try chat with scripted replies"))
                }
            }
        }
    }
}
