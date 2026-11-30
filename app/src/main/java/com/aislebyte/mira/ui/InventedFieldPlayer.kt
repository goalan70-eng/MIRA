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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.aislebyte.core.*
import kotlinx.coroutines.delay

private const val FIELD_TICK_MS = 350L

@Composable
internal fun InventedFieldPlayer(d: InventedField, t: MiraCopy, regenerate: () -> Unit, edit: () -> Unit) {
    var state by remember(d) { mutableStateOf(d.start) }
    var running by remember(d) { mutableStateOf(false) }
    var input by remember(d) { mutableStateOf(FieldInput.WAIT) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(d, running, owner) {
        if (running) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (state.outcome == RuleOutcome.PLAY) {
                delay(FIELD_TICK_MS)
                state = d.step(state,input)
                input = FieldInput.WAIT
            }
        }
    }
    Text(d.title, style = MaterialTheme.typography.headlineSmall)
    val aim = when (d.goal) {
        FieldGoal.EXIT -> if (d.target == 0) t("출구까지 가세요.", "Reach the exit.") else
            t("${d.itemName} ${d.target}개를 모아 출구로 가세요.", "Collect ${d.target} × ${d.itemName} and reach the exit.")
        FieldGoal.GATHER -> t("${d.itemName} ${d.target}개를 모으세요.", "Collect ${d.target} × ${d.itemName}.")
        FieldGoal.CLEAR -> t("${d.foeName} ${d.target}개를 없애세요.", "Clear ${d.target} × ${d.foeName}.")
        FieldGoal.SURVIVE -> t("시간이 끝날 때까지 버티세요.", "Survive until time runs out.")
    }
    Text(aim)
    Text(if (d.motion == FieldMotion.RUN) t("자동으로 오른쪽으로 달려요. 바닥에서 점프하세요.", "You run right automatically. Jump from solid ground.")
        else t("화살표를 눌러 한 칸씩 이동하세요.", "Tap an arrow to move one tile."))
    if (d.enemyCount > 0) {
        val koCharge = when (d.trigger) {
            FieldTrigger.IDLE -> "멈춰 있으면"
            FieldTrigger.MOVE -> "이동하면"
            FieldTrigger.AUTO -> "자동으로"
        }
        val koText = koCharge + " ${d.period}박자마다 가까운 ${d.foeName}" +
            if (d.effect == FieldEffect.PUSH) " 밀어내기" else " 제거"
        val steps = if (d.period == 1) "1 step" else "${d.period} steps"
        val verb = if (d.effect == FieldEffect.PUSH) "push back" else "clear"
        val enText = when (d.trigger) {
            FieldTrigger.IDLE -> "Stand still for $steps to $verb nearby ${d.foeName}."
            FieldTrigger.MOVE -> "Move for $steps to $verb nearby ${d.foeName}."
            FieldTrigger.AUTO -> "${if (d.effect == FieldEffect.PUSH) "Pushes back" else "Clears"} nearby ${d.foeName} every $steps."
        }
        Text(t(koText, enText), style = MaterialTheme.typography.bodySmall)
    }
    val seconds = ((d.limit - state.tick) * FIELD_TICK_MS + 999) / 1000
    val status = t("남은 시간 ${seconds}초", "${seconds}s left") + "  ·  " + when (d.goal) {
        FieldGoal.CLEAR -> "${d.foeName} ${Integer.bitCount(state.cleared)}/${d.target}"
        FieldGoal.SURVIVE -> t("위치", "Position") + " ${state.cell % d.width + 1}, ${state.cell / d.width + 1}"
        else -> "${d.itemName} ${Integer.bitCount(state.items)}/${d.pickups.size}"
    }
    Text(status, Modifier.testTag("field_status"))
    Canvas(Modifier.fillMaxWidth().aspectRatio(d.width.toFloat()/d.height).clip(RoundedCornerShape(10.dp))
        .background(Color(0xff142133)).testTag("field_board").semantics { contentDescription = aim + " " + status }) {
        val w = size.width / d.width
        val h = size.height / d.height
        fun center(index: Int) = Offset((index % d.width + .5f)*w, (index / d.width + .5f)*h)
        for ((y,row) in d.rows.withIndex()) for ((x,tile) in row.withIndex()) {
            val corner = Offset(x*w,y*h)
            if (tile == '#') drawRect(Color(0xff62798b),corner,Size(w,h))
            if (tile == 'E') drawRect(Color(0xff70e3b1),corner + Offset(.16f*w,.1f*h),Size(.68f*w,.8f*h),style=Stroke(3f))
        }
        d.pickups.forEachIndexed { i, cell ->
            if (state.items and (1 shl i) == 0) drawCircle(Color(0xffffd165),w*.18f,center(cell))
        }
        repeat(d.enemyCount) { i ->
            val cell = d.enemyCell(i,state)
            if (cell >= 0) drawRect(Color(0xffff806f),center(cell)-Offset(w*.28f,h*.28f),Size(w*.56f,h*.56f))
        }
        if (state.pulse) drawCircle(Color(0xffa7eafe),w*.8f,center(state.cell),style = Stroke(3f))
        drawCircle(Color(0xff75deff),w*.29f,center(state.cell))
    }
    if (state.outcome == RuleOutcome.PLAY) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton({ running = !running; input = FieldInput.WAIT }, modifier = Modifier.testTag("field_start"),
                contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(if (running) t("멈춤", "Pause") else t("시작", "Play"))
            }
            val buttons = if (d.motion == FieldMotion.RUN) listOf(FieldInput.JUMP to t("점프","Jump")) else
                listOf(FieldInput.LEFT to "←", FieldInput.UP to "↑", FieldInput.DOWN to "↓", FieldInput.RIGHT to "→")
            buttons.forEach { (move, label) ->
                Button({ input = move }, enabled = running, contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.weight(1f).testTag("field_" + move.name)) { Text(label) }
            }
        }
    } else {
        Text(if (state.outcome == RuleOutcome.WON) t("목표 달성!", "Goal reached!") else t("게임 종료", "Game over"),
            Modifier.testTag(if (state.outcome == RuleOutcome.WON) "field_won" else "field_lost"))
    }
    Row {
        TextButton({ running = false; state = d.start; input = FieldInput.WAIT }, Modifier.testTag("field_replay")) {
            Text(t("다시 플레이", "Replay"))
        }
        TextButton(regenerate, Modifier.testTag("field_regenerate")) { Text(t("같은 주제로 새로 제작", "New game (same theme)")) }
    }
    TextButton(edit, Modifier.testTag("field_edit")) { Text(t("주제 바꾸기", "Change theme")) }
}
