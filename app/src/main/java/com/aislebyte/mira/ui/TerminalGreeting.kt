package com.aislebyte.mira.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.aislebyte.core.Language

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TerminalGreeting(draft: String, busy: Boolean, edit: (String) -> Unit, accept: (Language, Boolean) -> Unit) {
    var awaitingChoice by rememberSaveable { mutableStateOf(false) }
    val choose = awaitingChoice && draft.isNotBlank()
    fun submit() {
        val language = greetingLanguage(draft)
        if (language == null) awaitingChoice = true else accept(language, true)
    }
    Box(Modifier.fillMaxSize().background(MiraPalette.Ink).safeDrawingPadding().imePadding(),
        contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val terminal = LocalAppearanceSettings.current.terminalChat
            Text(if (terminal) "MIRA ›" else "MIRA", color = MiraPalette.Sage, fontFamily = if (terminal) FontFamily.Monospace else MaterialTheme.typography.headlineMedium.fontFamily,
                style = MaterialTheme.typography.headlineMedium)
            Text("안녕하세요 · Hello", color = MiraPalette.Text, style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(draft, { if (it.length <= 1000) { edit(it); awaitingChoice = false } },
                modifier = Modifier.fillMaxWidth().testTag("greeting_input"), singleLine = true, enabled = !busy,
                label = { Text("첫 인사 · Say hello") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (draft.isNotBlank()) submit() }))
            if (choose) Text("언어를 선택해 주세요 · Choose a language", color = MiraPalette.Text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(::submit, enabled = draft.isNotBlank() && !busy, modifier = Modifier.testTag("greeting_send")) {
                    Text("보내기 · Send")
                }
                TextButton({ accept(Language.KO, choose) }, Modifier.testTag("greeting_KO"), enabled = !busy) { Text("한국어") }
                TextButton({ accept(Language.EN, choose) }, Modifier.testTag("greeting_EN"), enabled = !busy) { Text("English") }
            }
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
