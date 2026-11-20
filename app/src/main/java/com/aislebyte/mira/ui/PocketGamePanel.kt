package com.aislebyte.mira.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.aislebyte.core.*
import com.aislebyte.mira.ai.GameModelUnavailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun PocketGamePanel(
    initialTheme: String, t: MiraCopy, generate: suspend (String) -> String, onClose: () -> Unit,
) {
    var theme by remember { mutableStateOf(initialTheme) }
    var round by remember { mutableStateOf<EscapeRound?>(null) }
    var arcade by remember { mutableStateOf<ArcadeDesign?>(null) }
    var chosen by remember { mutableStateOf(requestedPocketControlMode(initialTheme)) }
    var field by remember { mutableStateOf<InventedField?>(null) }
    var authored by remember { mutableStateOf<InventedGame?>(null) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var guide by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun runModel(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        notice = ""
        scope.launch {
            try {
                if (withTimeoutOrNull(90_000) { work(); true } != true)
                    notice = t("응답 시간이 길어졌어요. 다시 시도해 주세요.", "The model timed out. Please try again.")
            } catch (e: GameModelUnavailable) {
                notice = if (e.readiness == Availability.UNAVAILABLE)
                    t("이 기기에서는 게임을 생성할 Gemini Nano를 사용할 수 없어요.", "Gemini Nano is unavailable on this device.")
                else availabilityLabel(e.readiness, t)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice = t("기기 모델의 응답을 받지 못했어요. 다시 시도해 주세요.", "Couldn't get an on-device response. Please try again.")
            } finally { busy = false }
        }
    }

    fun createGame() {
        if (theme.isBlank()) return
        runModel {
            when (val created = createPocketGame(theme, t.ko, chosen, generate)) {
                is PocketCreation.Field -> field = created.design
                is PocketCreation.Rules -> authored = created.design
                is PocketCreation.Arcade -> arcade = created.design
                is PocketCreation.Escape -> round = EscapeRound(created.design)
                null -> notice = t("이길 수 있는 규칙을 만들지 못했어요. 다시 생성해 주세요.",
                    "Couldn't create a playable design. Please generate again.")
            }
        }
    }
    LaunchedEffect(Unit) { if (initialTheme.isNotBlank()) createGame() }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(
        usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn,
    )) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(t("미니게임", "Mini games"), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClose, Modifier.testTag("game_close")) { Text(t("닫기", "Close")) }
                }
                val play = round
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (notice.isNotEmpty()) Text(notice, Modifier.testTag("game_notice"))
                    if (busy) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(if (play == null) t("기기에서 게임을 만드는 중…", "Designing your game on this device…")
                            else t("단서를 살펴보는 중…", "Reading the discovered clues…"))
                    }
                    val activeArcade = arcade
                    val rules = authored
                    val spatial = field
                    if (spatial != null) {
                        key(spatial) { InventedFieldPlayer(spatial, t,
                            regenerate = { field = null; createGame() },
                            edit = { field = null; notice = "" }) }
                    } else if (rules != null) {
                        key(rules) { InventedGamePlayer(rules, t,
                            regenerate = { authored = null; createGame() },
                            changeTheme = { authored = null; notice = "" }) }
                    } else if (activeArcade != null) {
                        key(activeArcade) { ArcadePlayer(activeArcade, t) { arcade = null; chosen = null; notice = "" } }
                    } else if (play == null) {
                        Text(t("어떤 게임을 하고 싶은지 적어 주세요. 기기의 AI가 요청에 맞춰 맵과 조작 규칙, 또는 턴제 게임의 목표와 선택지를 만들어요.", "Describe the game you want. On-device AI designs a map and movement rules or a turn-based game with its own goals and choices."))
                        FilterChip(selected = chosen == null, enabled = !busy, onClick = { chosen = null; notice = "" },
                            label = { Text(t("AI 자유 제작", "Invent a game")) }, modifier = Modifier.testTag("genre_FREE"))
                        PocketGenre.entries.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                row.forEach { option ->
                                    FilterChip(selected = chosen == option, enabled = !busy,
                                        onClick = { chosen = option; notice = "" },
                                        label = { Text(t(option.ko, option.en)) },
                                        modifier = Modifier.testTag("genre_" + option.name))
                                }
                            }
                        }
                        OutlinedTextField(theme, { theme = it.take(240); notice = "" }, enabled = !busy,
                            label = { Text(t("어떤 게임을 만들까요?", "Describe your game")) },
                            placeholder = { Text(t("예: 달 기지의 산소를 아껴 구조 신호를 보내는 게임", "Send a distress signal before the moon base runs out of oxygen")) },
                            modifier = Modifier.fillMaxWidth().testTag("game_theme"))
                        Button(::createGame, enabled = theme.isNotBlank() && !busy, modifier = Modifier.testTag("game_create")) {
                            Text(t("이 주제로 만들기", "Create game"))
                        }
                    } else if (play.won) {
                        Text(t("탈출 성공!", "You escaped!"), Modifier.testTag("game_won"), style = MaterialTheme.typography.headlineMedium)
                        Text(play.game.title)
                        Button({
                            round = null; chosen = null; code = ""; guide = ""; question = ""; notice = ""
                        }) { Text(t("다른 게임 만들기", "Create another game")) }
                    } else {
                        Text(play.game.title, style = MaterialTheme.typography.headlineSmall)
                        Text(play.game.rooms[play.roomIndex], style = MaterialTheme.typography.titleMedium)
                        Text(t("물건을 조사해 숫자를 모으세요. 두 단서를 찾으면 다음 장소가 열려요.",
                            "Inspect objects for digits. Two discoveries open the next room."))
                        for ((i, clue) in play.game.clues.withIndex()) {
                            if (play.discovered(i)) {
                                Text(clue.objectName + " · " + clue.discovery)
                                Text(t("새겨진 숫자", "Engraved digit") + " " + play.mark(i), Modifier.testTag("game_digit_$i"))
                            } else if (i < 2 || play.roomIndex == 1) {
                                OutlinedButton({ round = play.inspect(i); guide = ""; notice = "" }, enabled = !busy,
                                    modifier = Modifier.testTag("game_object_$i")) { Text(t("조사하기 · ", "Inspect · ") + clue.objectName) }
                            }
                        }
                        if (play.canUnlock) {
                            Text(t("잠금장치에 적힌 순서", "Order on the lock"))
                            Text(play.game.order.joinToString(" → ") { play.game.clues[it].objectName })
                            OutlinedTextField(code, { code = it.filter { c -> c in '0'..'9' }.take(3) }, singleLine = true,
                                label = { Text(t("세 자리 암호", "Three-digit code")) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                modifier = Modifier.testTag("game_code"))
                            Button({
                                val next = play.unlock(code)
                                round = next
                                notice = if (next.won) "" else t("순서가 맞지 않아요. 물건의 숫자를 다시 살펴보세요.",
                                    "That code didn't open the lock. Check the order of the objects.")
                            }, enabled = !busy && code.length == 3, modifier = Modifier.testTag("game_unlock")) { Text(t("탈출하기", "Unlock exit")) }
                        }
                        HorizontalDivider()
                        if (guide.isNotEmpty()) Text(guide, Modifier.testTag("game_reply"))
                        OutlinedTextField(question, { question = it.take(160) }, enabled = !busy,
                            label = { Text(t("찾은 단서에 대해 MIRA에게 묻기", "Ask MIRA about your discoveries")) },
                            modifier = Modifier.fillMaxWidth().testTag("game_question"))
                        TextButton({
                            val prompt = play.guidePrompt(question, t.ko)
                            runModel {
                                val answer = generate(prompt).trim()
                                if (answer.isBlank()) notice = t("답을 얻지 못했어요. 다시 물어보세요.", "No answer. Try asking again.")
                                else { guide = answer.take(400); question = "" }
                            }
                        }, enabled = !busy && question.isNotBlank(), modifier = Modifier.testTag("game_ask")) { Text(t("물어보기", "Ask")) }
                    }
                }
            }
        }
    }
}
