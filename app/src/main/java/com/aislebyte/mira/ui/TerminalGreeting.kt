package com.aislebyte.mira.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aislebyte.core.Language

/**
 * Simple two-step first-run setup:
 * 1) Choose language (한국어 / English)
 * 2) Choose interface style (일반 챗봇 / 터미널)
 */
@Composable
internal fun TerminalGreeting(
    busy: Boolean,
    complete: (Language, Boolean) -> Unit,
) {
    var chosenLanguage by rememberSaveable { mutableStateOf<Language?>(null) }
    val step = if (chosenLanguage == null) 0 else 1
    val ko = chosenLanguage != Language.EN
    BackHandler(enabled = step == 1 && !busy) { chosenLanguage = null }

    Box(
        Modifier
            .fillMaxSize()
            .background(MiraPalette.Ink)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "MIRA",
                    color = MiraPalette.Sage,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    "${step + 1} / 2",
                    style = MaterialTheme.typography.labelMedium,
                    color = MiraPalette.Muted,
                )
            }
            LinearProgressIndicator(
                progress = { (step + 1) / 2f },
                modifier = Modifier.fillMaxWidth(),
            )
            if (chosenLanguage == null) {
                Text(
                    "언어를 선택해 주세요\nChoose your language",
                    color = MiraPalette.Text,
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    "대화·사진·문서를 폰 밖으로 보내지 않는 로컬 AI · Private on-device AI",
                    color = MiraPalette.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(4.dp))
                SetupChoiceCard(
                    title = "한국어",
                    subtitle = "한국어로 MIRA를 시작합니다",
                    tag = "greeting_KO",
                    enabled = !busy,
                    onClick = { chosenLanguage = Language.KO },
                )
                SetupChoiceCard(
                    title = "English",
                    subtitle = "Start MIRA in English",
                    tag = "greeting_EN",
                    enabled = !busy,
                    onClick = { chosenLanguage = Language.EN },
                )
            } else {
                val lang = chosenLanguage!!
                Text(
                    if (ko) "어떤 화면으로 시작할까요?" else "Choose your chat interface",
                    color = MiraPalette.Text,
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    if (ko) "나중에 왼쪽 서랍이나 설정에서 언제든 바꿀 수 있어요."
                    else "You can switch anytime from the drawer or settings.",
                    color = MiraPalette.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(4.dp))
                SetupChoiceCard(
                    title = if (ko) "일반 챗봇" else "Classic Chatbot",
                    subtitle = if (ko) "깔끔한 화이트 챗봇 화면 · 왼쪽 스와이프 채팅 목록"
                    else "Clean light chatbot UI with swipe-in chat list",
                    tag = "setup_layout_chat",
                    enabled = !busy,
                    onClick = { complete(lang, false) },
                )
                SetupChoiceCard(
                    title = if (ko) "터미널" else "Terminal",
                    subtitle = if (ko) "다크 CLI 화면 · /명령어 자동완성 · tmux 세션 서랍"
                    else "Dark CLI interface with /commands, autocomplete & tmux drawer",
                    tag = "setup_layout_terminal",
                    monospaceTitle = true,
                    enabled = !busy,
                    onClick = { complete(lang, true) },
                )
                TextButton(
                    onClick = { chosenLanguage = null },
                    enabled = !busy,
                    modifier = Modifier.testTag("setup_back"),
                ) {
                    Text(if (ko) "언어 다시 고르기" else "Change language")
                }
            }
        }
    }
}

@Composable
private fun SetupChoiceCard(
    title: String,
    subtitle: String,
    tag: String,
    enabled: Boolean,
    monospaceTitle: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = MiraPalette.Panel,
        contentColor = MiraPalette.Text,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MiraPalette.Line),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 76.dp)
            .testTag(tag),
    ) {
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = if (monospaceTitle) FontFamily.Monospace else MaterialTheme.typography.titleMedium.fontFamily,
                ),
                color = MiraPalette.Text,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MiraPalette.Muted,
            )
        }
    }
}

@Composable
internal fun TerminalLanguageSweep(serial: Int, reducedMotion: Boolean, modifier: Modifier) {
    var seen by remember { mutableIntStateOf(serial) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(serial, reducedMotion) {
        if (serial != seen && !reducedMotion) {
            seen = serial
            progress.snapTo(0f)
            progress.animateTo(1f, tween(680, easing = LinearEasing))
        } else {
            seen = serial
            progress.snapTo(1f)
        }
    }
    if (!reducedMotion && progress.value < 1f) {
        val accent = MiraPalette.Sage
        val ink = MiraPalette.Ink
        Canvas(modifier.testTag("terminal_language_sweep")) {
            val y = size.height * progress.value
            drawRect(ink.copy(alpha = .70f), Offset(0f, y), Size(size.width, size.height - y))
            val trail = 26.dp.toPx()
            drawRect(Brush.verticalGradient(listOf(accent.copy(alpha = 0f), accent.copy(alpha = .15f)), y - trail, y),
                Offset(0f, y - trail), Size(size.width, trail))
            drawLine(accent.copy(alpha = .45f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
    }
}
