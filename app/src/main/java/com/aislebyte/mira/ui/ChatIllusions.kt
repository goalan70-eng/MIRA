package com.aislebyte.mira.ui

import android.media.MediaPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.aislebyte.core.SceneEffect
import com.aislebyte.mira.R
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.text.BreakIterator

@Composable
internal fun illusionProgress(cue: SceneEffect?, eventId: String?, duration: Long): Float {
    if (cue == null) return 0f
    var fraction by remember(cue, eventId) { mutableFloatStateOf(0f) }
    LaunchedEffect(cue, eventId, duration) {
        val start = android.os.SystemClock.elapsedRealtime()
        do {
            fraction = ((android.os.SystemClock.elapsedRealtime() - start).toFloat() / duration).coerceIn(0f, 1f)
            if (fraction < 1f) kotlinx.coroutines.delay(24)
        } while (fraction < 1f)
    }
    return fraction
}

@Composable
internal fun rememberReturnPulse(room: String, eligible: Boolean): Boolean {
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var away by remember(room, eligible) { mutableLongStateOf(-1L) }
    var last by remember(room) { mutableLongStateOf(-1L) }
    var visible by remember(room, eligible) { mutableStateOf(false) }
    if (eligible) DisposableEffect(room, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            val now = android.os.SystemClock.elapsedRealtime()
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> { away = now; visible = false }
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    if (away >= 0 && now - away >= 8_000 && (last < 0 || now - last >= 900_000)) {
                        visible = true
                        last = now
                    }
                    away = -1L
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(visible) { if (visible) { kotlinx.coroutines.delay(900); visible = false } }
    return eligible && visible
}

/** A projection only. The caller keeps the editable value, send action and stored reply. */
internal fun ghostDraft(input: String, phrase: String, progress: Float): String {
    if (progress < .32f) {
        val chars = BreakIterator.getCharacterInstance().apply { setText(input); last() }
        // Backspace complete characters, including combining marks.
        val keep = (input.length * (1 - progress / .32f)).toInt().coerceIn(0, input.length)
        val end = if (chars.isBoundary(keep)) keep else chars.preceding(keep)
        return input.take(end)
    }
    return if (progress >= .82f) "" else phrase.take((phrase.length * ((progress - .32f) / .40f)).toInt().coerceIn(0, phrase.length)) + "▏"
}

/** Select from a fixed vocabulary, so private words never enter the director payload. */
internal fun punctuationEcho(recentUserLines: List<String>): String? {
    val marks = listOf("...", "ㅋㅋ", "ㅎㅎ", "!!", "??", "…", "ㅇㅋ", "넹", "마자", "yep", "lol")
    val recent = recentUserLines.takeLast(6)
    return marks.map { mark -> mark to recent.count { mark in it } }
        .filter { it.second >= 2 }.maxByOrNull { it.second }?.first
}

internal fun acrosticNote(ko: Boolean, question: String) = if (ko && listOf("맞춤법", "조사 ", "문법").any { it in question }) {
    """
        마침표를 어디 찍을지 헷갈리면
        지금 쓴 문장을 소리 내 읽어 봐요.
        막 숨이 모자라려는 곳에서
        줄을 한번 끊어 보세요.
        내 귀에 편한 길이면 돼요.
        목에 힘줄 필요도 없어요.
        소곤소곤 말해도
        리듬은 제법 잘 들리거든요.
        로봇처럼 또박또박 읽기보다
        읽다가 걸린 낱말에 점을 찍어요.
        지우고 다시 읽어 보고,
        마음에 드는 쪽을 남겨요.
    """.trimIndent()
} else if (ko) {
    """
        숨 돌릴 때 듣던 노래가 있나요?
        참 좋아했는데 제목을 잊었다면
        아는 대목만 흥얼거려 봐요.
        봐 둔 영화에서 들은 건지,
        누가 집에서 자주 틀던 곡인지,
        가사보다 그런 게 먼저 떠오르기도 해요.
        계속 한 소절만 맴돌아도 괜찮아요.
        속도를 조금 늦춰 보면
        쉬는 박자 하나가 생각날 거예요.
        지금은 그만큼이면 충분해요.
    """.trimIndent()
} else {
    """
        If you want to keep a tune,
        Hum the part you remember.
        Even two notes will do.
        A tap on the table can mark the beat.
        Rest where the singer rests.
        Do it once more, a little slower.
        The gaps are part of the tune.
        Write those down as little dashes.
        One line is enough.
    """.trimIndent()
}

internal fun projectedReply(original: String, cue: SceneEffect?, progress: Float, ko: Boolean, question: String = ""): String = when (cue?.takeIf { it.enabled }) {
    SceneEffect.ACROSTIC_REPLY -> acrosticNote(ko, question) + "\n\n" + original
    SceneEffect.RETRACTED_REPLY -> if (progress < .6f) {
        if (ko) "여기 한 줄이 더 있었는데." else "There was another line here."
    } else original
    SceneEffect.TEXT_DECAY -> {
        val limit = (progress.coerceIn(0f, 1f) * 42).toInt()
        buildString {
            var n = 0
            original.codePoints().forEach { cp ->
                if (n >= limit || cp != 32) appendCodePoint(cp)
                if (n < limit && Character.isLetter(cp) && n % 4 == 0) append('\u0337')
                if (n < limit && n % 13 == 9 && Character.isLetter(cp)) appendCodePoint(cp)
                n++
            }
        }
    }
    else -> original
}

@Composable
internal fun IllusionOverlay(cue: SceneEffect?, progress: Float, returning: Boolean, t: MiraCopy, modifier: Modifier = Modifier, durationMs: Long = 500L) {
    if (cue == SceneEffect.TERMINAL_RESET) {
        Box(modifier.fillMaxSize().background(Color(0xff09100d)).testTag("mira_terminal").clearAndSetSemantics {},
            contentAlignment = Alignment.CenterStart) {
            if (progress >= .22f) Text(
                if (progress < .62f) "mira/chat  ·  frame lost\n_"
                else "mira/chat  ·  frame lost\n> restore session\n" + t("여기서 이어갈까요? ▏", "Shall we continue? ▏"),
                modifier = Modifier.padding(20.dp), color = Color(0xff8dcaa2),
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
        }
        return
    }
    val label = when {
        cue == SceneEffect.CLOCK_BLEED -> {
            val now = remember { LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) }
            t("이 줄에 남은 시각  $now", "Timestamp left on this line  $now")
        }
        cue == SceneEffect.STATUS_ECHO -> if (progress < .55f) "MIRA  /  SIGNAL  ▰▱▱  1%" else "MIRA  /  LENS  ●"
        cue == SceneEffect.TYPING_STALL -> if (progress < .8f) t("누군가 입력 중…", "Someone is typing…") else t("응", "Yes")
        cue == SceneEffect.DRAFT_TAKEOVER && progress >= .82f -> t("나가지 마", "Stay here")
        returning || cue == SceneEffect.RETURN_ECHO -> t("자리를 비운 사이 커서가 한 칸 움직였다.", "The cursor moved one space while you were away.")
        else -> null
    }
    if (cue == SceneEffect.MICRO_SHADOW && progress >= 0f && progress * durationMs < 50f) {
        Canvas(modifier.fillMaxSize().testTag("micro_shadow").clearAndSetSemantics {}) {
            val r = size.minDimension * .075f
            val at = Offset(size.width * .78f, size.height * .38f)
            drawCircle(Color.Black.copy(alpha = .65f), r, at)
            drawOval(Color.Black.copy(alpha = .52f), at + Offset(-r * 1.7f, r * .8f),
                androidx.compose.ui.geometry.Size(r * 3.4f, r * 4))
        }
    }
    if (label == null) return
    val alignment = when (cue) {
        SceneEffect.DRAFT_TAKEOVER -> Alignment.BottomEnd
        SceneEffect.STATUS_ECHO, SceneEffect.CLOCK_BLEED -> Alignment.TopEnd
        else -> Alignment.BottomStart
    }
    Box(modifier.fillMaxSize().padding(16.dp), contentAlignment = alignment) {
        Surface(modifier = Modifier.testTag("illusion_caption").clearAndSetSemantics {}, shape = MaterialTheme.shapes.small,
            color = if (cue == SceneEffect.DRAFT_TAKEOVER) MiraPalette.UserBubble else MiraPalette.Panel) {
            Text(label, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = MiraPalette.Text,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun PhantomDismiss(progress: Float, t: MiraCopy) {
    var touched by remember { mutableStateOf(false) }
    val shifted = touched || progress > .65f
    Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = if (shifted) Alignment.CenterEnd else Alignment.Center) {
        TextButton(onClick = { touched = true }, modifier = Modifier.testTag("phantom_dismiss")) {
            Text(if (shifted) t("계속하기", "Continue") else t("취소", "Cancel"))
        }
    }
}

@Composable
internal fun IllusionSound(cue: SceneEffect?) {
    val context = LocalContext.current
    val clip = when (cue) {
        SceneEffect.STATIC_CUT -> R.raw.mira_static_cut
        SceneEffect.SCRATCH_KEYS -> R.raw.mira_scratch_keys
        else -> return
    }
    DisposableEffect(clip, context) {
        val player = runCatching { MediaPlayer.create(context, clip) }.getOrNull()
        try {
            player?.setVolume(.30f, .30f)
            player?.start()
        } catch (_: IllegalStateException) { /* Audio may be unavailable during route changes. */ }
        onDispose { player?.release() }
    }
}
