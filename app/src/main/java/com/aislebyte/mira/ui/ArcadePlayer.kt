package com.aislebyte.mira.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.aislebyte.core.*
import kotlinx.coroutines.delay

@Composable
internal fun ArcadePlayer(design: ArcadeDesign, t: MiraCopy, newGame: () -> Unit) {
    var replay by remember { mutableIntStateOf(0) }
    Text(design.title, style = MaterialTheme.typography.headlineSmall)
    Text(t(design.genre.ko, design.genre.en), style = MaterialTheme.typography.labelLarge)
    key(replay) {
        when (design.genre) {
            PocketGenre.PLATFORM, PocketGenre.SURVIVOR -> ActionRound(design, t)
            PocketGenre.DUEL -> DuelRound(design, t)
            PocketGenre.LIGHTS -> LightsRound(design, t)
            PocketGenre.ESCAPE, PocketGenre.QUIZ, PocketGenre.STORY -> error("Not an arcade genre")
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton({ replay++ }, Modifier.testTag("arcade_restart")) { Text(t("다시 플레이", "Replay")) }
        TextButton(newGame, Modifier.testTag("arcade_new")) { Text(t("다른 게임 만들기", "Create another game")) }
    }
}

@Composable
private fun Outcome(won: Boolean, t: MiraCopy) {
    Text(if (won) t("성공!", "You won!") else t("게임 종료", "Game over"),
        Modifier.testTag(if (won) "arcade_won" else "arcade_lost"), style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun DuelRound(d: ArcadeDesign, t: MiraCopy) {
    var state by remember { mutableStateOf(DuelState()) }
    Text("${d.hero} ♥ ${state.hp}   ·   ${d.target} ♥ ${state.enemy}")
    if (state.hp == 0 || state.enemy == 0) { Outcome(state.enemy == 0, t); return }
    val intent = when (d.pattern[state.turn % d.pattern.size]) {
        1 -> t("빠른 공격", "Quick strike")
        2 -> t("강한 공격", "Heavy strike")
        else -> t("휴식", "Rest")
    }
    Text(t("상대의 다음 행동 · ", "Enemy's next move · ") + intent)
    Text(t("방어하면 반격해요. 상대가 쉴 때 공격하면 피해가 두 배예요.",
        "Guard to counter a strike. Attacking a resting opponent deals double damage."))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DuelMove.entries.forEach { move ->
            val label = when (move) {
                DuelMove.ATTACK -> t("공격", "Attack")
                DuelMove.GUARD -> t("방어", "Guard")
                DuelMove.RECOVER -> t("회복", "Heal")
            }
            OutlinedButton({ state = state.act(move, d.pattern) }, Modifier.testTag("duel_" + move.name),
                contentPadding = PaddingValues(horizontal = 12.dp)) { Text(label) }
        }
    }
}

@Composable
private fun LightsRound(d: ArcadeDesign, t: MiraCopy) {
    var board by remember { mutableIntStateOf(puzzleBoard(d.pattern)) }
    var moves by remember { mutableIntStateOf(0) }
    Text(t("${d.hero} 스위치로 ${d.target}의 불을 모두 끄세요.", "Toggle ${d.hero} to shut off ${d.target}."))
    Text(t("누르면 그 칸과 상하좌우가 함께 바뀌어요. · ${moves}회", "Tap a tile to flip it and its neighbors · $moves ${if (moves == 1) "move" else "moves"}"))
    if (board == 0) { Outcome(true, t); return }
    repeat(3) { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { column ->
                val index = row * 3 + column
                val on = board and (1 shl index) != 0
                val label = t("${index + 1}번 " + if (on) "켜짐" else "꺼짐",
                    "Tile ${index + 1} " + if (on) "on" else "off")
                FilledTonalButton({ board = flipLight(board, index); moves++ },
                    modifier = Modifier.size(64.dp).testTag("tile_$index").semantics { contentDescription = label },
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = if (on) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant), contentPadding = PaddingValues(0.dp)) {
                    Text(if (on) "●" else "○")
                }
            }
        }
    }
}

@Composable
private fun ActionRound(d: ArcadeDesign, t: MiraCopy) {
    val platform = d.genre == PocketGenre.PLATFORM
    val track = remember(d) { if (platform) JumpTrack(d.pattern) else null }
    var runner by remember { mutableStateOf(RunnerState()) }
    var wave by remember { mutableStateOf(WaveState()) }
    var running by remember { mutableStateOf(false) }
    val over = if (track != null) runner.lost || runner.x >= track.finish else wave.finished
    val owner = LocalLifecycleOwner.current
    val choosingUpgrade = !platform && wave.choosingUpgrade
    LaunchedEffect(running, over, choosingUpgrade, owner) {
        if (running && !over && !choosingUpgrade) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(if (platform) 220L else 250L)
                if (track != null) runner = runner.tick(track) else wave = wave.tick(d.pattern)
            }
        }
    }
    Text(if (platform) t("${d.hero}와 함께 틈을 뛰어넘어 ${d.target}까지 가세요.",
        "Jump the gaps with ${d.hero} to reach ${d.target}.") else
        t("${d.hero}의 사격은 자동이에요. 좌우로 ${d.target}을 피하고 끝까지 버티세요.",
            "${d.hero} fires automatically. Switch lanes to dodge ${d.target} and survive."))
    val status = if (track != null) t("이동", "Distance") + " ${runner.x}/${track.finish}"
        else "♥ ${wave.hp}   ·   " + t("남은 시간", "Time left") + " ${(WaveState.END - wave.time + 3) / 4}s   ·   " + t("처치", "Defeated") + " ${wave.kills}"
    Text(status, Modifier.testTag("arcade_status"))
    val hero = Color(0xFF62E4C8)
    val ground = Color(0xFF8A90BE)
    val enemy = Color(0xFFFF996F)
    Canvas(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF172135))
        .semantics { contentDescription = status }) {
        val w = size.width
        val h = size.height
        if (track != null) {
            val unit = w / 12f
            for (i in -2..10) {
                val world = runner.x + i
                val x = (i + 2) * unit
                if (world <= track.finish && world !in track.gaps)
                    drawRect(ground, Offset(x, h * .76f), Size(unit + 1, h * .24f))
                if (world == track.finish) drawRect(enemy, Offset(x, h * .32f), Size(unit * .28f, h * .44f))
            }
            val height = when (runner.air) { 1, 4 -> .15f; 2, 3 -> .26f; else -> 0f }
            drawCircle(hero, unit * .32f, Offset(2.5f * unit, h * (.76f - height) - unit * .32f))
        } else {
            for (i in 1..2) drawLine(ground, Offset(w * i / 3f, 0f), Offset(w * i / 3f, h), 2f)
            fun laneX(lane: Int) = w * (lane + .5f) / 3f
            val player = Offset(laneX(wave.lane), h * .86f)
            if (wave.shot) drawLine(hero, player, Offset(player.x, 0f), 3f)
            drawCircle(hero, h * .065f, player)
            wave.foes.forEach { foe ->
                val center = Offset(laneX(foe.lane), h * (.86f - foe.distance * .11f))
                drawRect(enemy, center - Offset(h * .045f, h * .045f), Size(h * .09f, h * .09f))
            }
        }
    }
    if (over) { Outcome(if (platform) !runner.lost else wave.hp > 0, t); return }
    if (choosingUpgrade) {
        Text(t("웨이브 강화 선택", "Choose a wave upgrade"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ wave = wave.equip(WaveUpgrade.RAPID_FIRE) }, Modifier.testTag("wave_rapid")) {
                Text(t("연사 강화", "Rapid fire"))
            }
            OutlinedButton({ wave = wave.equip(WaveUpgrade.SHIELD) }, Modifier.testTag("wave_shield")) {
                Text(t("보호막 +1", "Shield +1"))
            }
        }
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton({ running = !running }, modifier = Modifier.testTag("arcade_start")) {
            Text(if (running) t("일시정지", "Pause") else t("플레이", "Play"))
        }
        if (platform) {
            Button({ runner = runner.jump() }, enabled = running, modifier = Modifier.testTag("arcade_jump")) { Text(t("점프", "Jump")) }
        } else {
            Button({ wave = wave.move(-1) }, enabled = running && wave.lane > 0, modifier = Modifier.testTag("arcade_left")) { Text("←") }
            Button({ wave = wave.move(1) }, enabled = running && wave.lane < 2, modifier = Modifier.testTag("arcade_right")) { Text("→") }
        }
    }
}
