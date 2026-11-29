package com.aislebyte.mira.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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

@OptIn(ExperimentalLayoutApi::class)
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
    redactPhoto: (() -> Unit)? = null,
    reviewDocument: (() -> Unit)? = null,
    duplicatePhotos: (() -> Unit)? = null,
) {
    if (availability == Availability.AVAILABLE && !replyFailed) return
    val appearance = LocalAppearanceSettings.current
    val terminal = appearance.terminalChat
    val bodyFont = terminalFontFamily(appearance)
    Surface(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = if (terminal) 12.dp else 16.dp)
            .padding(bottom = 6.dp)
            .testTag("chat_ai_readiness"),
        color = MiraPalette.Panel,
        contentColor = MiraPalette.Text,
        shape = RoundedCornerShape(if (terminal) 2.dp else 16.dp),
        border = BorderStroke(.5.dp, MiraPalette.Line),
    ) {
        Column {
            Row(
                Modifier.padding(start = 12.dp, end = 4.dp).heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    when {
                        checking -> t("기기 AI 확인 중…", "Checking on-device AI…")
                        replyFailed && availability == Availability.AVAILABLE ->
                            t("기기 AI가 이번 메시지에 답하지 못했어요.", "On-device AI couldn’t answer this message.")
                        else -> availabilityLabel(availability, t)
                    },
                    modifier = Modifier.weight(1f).padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFont),
                    color = MiraPalette.Muted,
                )
                if (!checking) when (availability) {
                    Availability.DOWNLOADABLE -> TextButton(onClick = download, modifier = Modifier.testTag("chat_ai_download")) {
                        Text(t("다운로드", "Download"), fontFamily = bodyFont)
                    }
                    Availability.FAILED -> TextButton(onClick = retry, modifier = Modifier.testTag("chat_ai_retry")) {
                        Text(t("다시 확인", "Check again"), fontFamily = bodyFont)
                    }
                    Availability.NOT_CONFIGURED, Availability.UNAVAILABLE ->
                        TextButton(onClick = diagnostics, modifier = Modifier.testTag("chat_ai_diagnostics")) {
                            Text(t("진단 열기", "Open diagnostics"), fontFamily = bodyFont)
                        }
                    Availability.DOWNLOADING, Availability.AVAILABLE -> Unit
                }
            }
            if (!checking && demo != null) {
                TextButton(
                    onClick = demo,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("chat_ai_try_demo"),
                ) {
                    Text(
                        if (unanswered) t("예시 답변으로 이 메시지에 답하기", "Try a scripted reply to this message")
                        else t("예시 답변으로 대화해 보기", "Try chat with scripted replies"),
                        fontFamily = bodyFont,
                    )
                }
            }
            val hasLocalTools = redactPhoto != null || reviewDocument != null || duplicatePhotos != null
            if (!checking && availability != Availability.AVAILABLE && hasLocalTools) {
                HorizontalDivider(thickness = .5.dp, color = MiraPalette.Line.copy(alpha = .65f))
                Column(
                    Modifier.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        t("기기 AI 없이도 오프라인 프라이버시 도구는 바로 쓸 수 있어요.", "Local privacy tools work offline even without on-device AI."),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = bodyFont),
                        color = MiraPalette.Muted,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (redactPhoto != null) {
                            TextButton(
                                onClick = redactPhoto,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.heightIn(min = 36.dp).testTag("chat_ai_tool_redact"),
                            ) { Text(t("사진 가리기", "Redact photo"), style = MaterialTheme.typography.labelMedium.copy(fontFamily = bodyFont)) }
                        }
                        if (reviewDocument != null) {
                            TextButton(
                                onClick = reviewDocument,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.heightIn(min = 36.dp).testTag("chat_ai_tool_document"),
                            ) { Text(t("문서 검토", "Review doc"), style = MaterialTheme.typography.labelMedium.copy(fontFamily = bodyFont)) }
                        }
                        if (duplicatePhotos != null) {
                            TextButton(
                                onClick = duplicatePhotos,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.heightIn(min = 36.dp).testTag("chat_ai_tool_duplicates"),
                            ) { Text(t("중복 사진 정리", "Duplicates"), style = MaterialTheme.typography.labelMedium.copy(fontFamily = bodyFont)) }
                        }
                    }
                }
            }
        }
    }
}
