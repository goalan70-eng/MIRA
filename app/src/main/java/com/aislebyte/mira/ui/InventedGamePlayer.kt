package com.aislebyte.mira.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aislebyte.core.*

@Composable
internal fun InventedGamePlayer(game: InventedGame, t: MiraCopy, regenerate: () -> Unit, changeTheme: () -> Unit) {
    var state by remember(game) { mutableStateOf(game.start) }
    fun condition(c: GameCondition): String {
        val name = if (c.meter == Meter.A) game.nameA else game.nameB
        return "$name ${c.op.sign} ${c.threshold}"
    }
    fun changes(c: GameChange): String = listOf(game.nameA to c.a, game.nameB to c.b)
        .filter { it.second != 0 }.joinToString(" · ") { (name, delta) ->
            name + " " + if (delta > 0) "+$delta" else delta.toString()
        }

    Text(game.title, style = MaterialTheme.typography.headlineSmall)
    Text(t("승리", "Win") + " · " + condition(game.win))
    Text(t("실패", "Lose") + " · " + condition(game.loss))
    Text(t("각 수치는 0~9예요. 마지막 턴까지 목표를 달성하세요.",
        "Each meter ranges from 0 to 9. Reach the goal by the final turn."), style = MaterialTheme.typography.bodySmall)
    if (game.interval > 0) Text(t("${game.interval}턴마다", if (game.interval == 1) "Every turn" else "Every ${game.interval} turns") + " · " + changes(game.event))
    HorizontalDivider()
    Text("${game.nameA} ${state.a}   ·   ${game.nameB} ${state.b}", Modifier.testTag("rules_meters"))
    val turnsLeft = game.turnLimit - state.turn
    Text(t("남은 턴 $turnsLeft", if (turnsLeft == 1) "1 turn left" else "$turnsLeft turns left"))
    when (game.outcome(state)) {
        RuleOutcome.PLAY -> game.actions.forEachIndexed { index, action ->
            OutlinedButton({ state = game.play(state, index) }, enabled = game.enabled(state, index),
                modifier = Modifier.fillMaxWidth().testTag("rules_move_$index")) {
                Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(action.label)
                    Text(changes(action.change), style = MaterialTheme.typography.bodySmall)
                    action.gate?.let { Text(t("필요 조건", "Requires") + " · " + condition(it),
                        style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        RuleOutcome.WON -> Text(t("목표를 달성했어요!", "Goal reached!"), Modifier.testTag("rules_won"))
        RuleOutcome.LOST -> Text(t("게임 종료", "Game over"), Modifier.testTag("rules_lost"))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton({ state = game.start }, Modifier.testTag("rules_replay")) { Text(t("다시 플레이", "Replay")) }
        TextButton(regenerate, Modifier.testTag("rules_regenerate")) { Text(t("같은 주제로 새로 제작", "New game (same theme)")) }
    }
    TextButton(changeTheme, Modifier.testTag("rules_edit")) { Text(t("주제 바꾸기", "Change theme")) }
}
