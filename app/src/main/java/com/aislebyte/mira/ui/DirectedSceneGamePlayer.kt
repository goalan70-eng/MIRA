package com.aislebyte.mira.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aislebyte.core.*
import com.aislebyte.mira.ai.GameModelUnavailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Render the director's drawing with the existing scene sandbox, inside the game only.
 * A still frame also respects reduced motion without changing the authored symbol. */
@Composable
internal fun GameSceneArt(trace: LayerTrace) {
    val cue = remember(trace) {
        LayerCue(LayerOp.TRACE, LayerTarget.FIELD, LayerTarget.FIELD, LayerWhen.ALWAYS, 0, 100, 1,
            LayerRegion(20, 15, 65, 85), LayerPose(0, 0, 0, 100, 55, 50), trace)
    }
    Box(Modifier.fillMaxWidth().height(64.dp).background(MaterialTheme.colorScheme.surfaceVariant)
        .sceneLayers(LayerTarget.FIELD, listOf(cue), .5f).testTag("game_director_art"))
}

@Composable
internal fun DirectedSceneGamePlayer(game: GameScenes, cover: LayerTrace?, t: MiraCopy,
    local: suspend (String) -> String, edit: () -> Unit) {
    var sceneId by remember(game) { mutableIntStateOf(0) }
    var points by remember(game) { mutableIntStateOf(0) }
    val shown = sceneId
    val scene = game.scenes[shown]
    Text(game.title, style = MaterialTheme.typography.headlineSmall)
    (scene.art ?: cover)?.let { GameSceneArt(it) }
    Text("MIRA  ›  " + scene.line, Modifier.testTag("director_game_line"))
    Text(t("점수", "Score") + "  $points", Modifier.testTag("director_game_score"))
    if (scene.choices.isEmpty()) {
        Button({ sceneId = 0; points = 0 }, Modifier.testTag("director_game_replay")) {
            Text(t("다른 길로 다시 플레이", "Try another path"))
        }
    } else scene.choices.forEachIndexed { i, choice ->
        OutlinedButton({
            if (sceneId == shown) { points += choice.points; sceneId = choice.target }
        }, Modifier.fillMaxWidth().testTag("director_game_choice_$i")) { Text(choice.label) }
    }
    if (scene.choices.isNotEmpty()) key(game, shown) {
        val scope = rememberCoroutineScope()
        var input by remember { mutableStateOf("") }
        var working by remember { mutableStateOf(false) }
        var unavailable by remember { mutableStateOf(false) }
        var unmatched by remember { mutableStateOf(false) }
        OutlinedTextField(input, { if (it.length <= 200) { input = it; unmatched = false; unavailable = false } }, enabled = !working,
            label = { Text(t("내 방식으로 행동하기", "Try your own action")) },
            modifier = Modifier.fillMaxWidth().testTag("deputy_game_input"))
        TextButton(enabled = !working && input.isNotBlank(), onClick = {
            if (!working) {
                working = true
                scope.launch {
                    try {
                        val choice = withTimeoutOrNull(20_000) { GameDeputy.choose(scene, input, local) }
                        if (choice != null && sceneId == shown) { points += choice.points; sceneId = choice.target }
                        else unmatched = true
                    } catch (c: CancellationException) { throw c }
                    catch (_: GameModelUnavailable) { unavailable = true }
                    catch (_: Exception) { unmatched = true }
                    finally { working = false }
                }
            }
        }, modifier = Modifier.testTag("deputy_game_act")) { Text(t("행동하기", "Act")) }
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("deputy_game_progress"))
        if (unavailable) Text(t("기기 AI를 사용할 수 없어요. 위 선택지로 계속할 수 있어요.",
            "On-device AI is unavailable. Continue with a choice above."))
        else if (unmatched) Text(t("이 행동을 연결할 수 없어요. 위 선택지로 계속할 수 있어요.",
            "That action doesn't fit this scene. Try wording it differently or pick a choice above."))
    }
    TextButton(edit) { Text(t("다른 게임 만들기", "Create another game")) }
}
