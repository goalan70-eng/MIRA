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
    initialTheme: String, t: MiraCopy, generate: suspend (String) -> String,
    cloudCreate: (suspend (String, Boolean, PocketGenre?) -> PocketCreation?)? = null,
    onClose: () -> Unit,
) {
    var localBrief by remember { mutableStateOf(initialTheme) }
    var cloudBrief by remember { mutableStateOf("") }
    val asksForCloud = remember(initialTheme) {
        initialTheme.contains("클라우드") || Regex("""\bcloud\b""", RegexOption.IGNORE_CASE).containsMatchIn(initialTheme)
    }
    var useCloud by remember { mutableStateOf(asksForCloud && cloudCreate != null) }
    val theme = if (useCloud) cloudBrief else localBrief
    var scenes by remember { mutableStateOf<GameScenes?>(null) }
    var gameArt by remember { mutableStateOf<LayerTrace?>(null) }
    var story by remember { mutableStateOf<DialogueAdventure?>(null) }
    var quiz by remember { mutableStateOf<PocketQuiz?>(null) }
    var round by remember { mutableStateOf<EscapeRound?>(null) }
    var arcade by remember { mutableStateOf<ArcadeDesign?>(null) }
    var chosen by remember { mutableStateOf(requestedPocketControlMode(initialTheme)) }
    var pickedGenre by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf<InventedField?>(null) }
    var authored by remember { mutableStateOf<InventedGame?>(null) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var guide by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun runModel(cloudRequest: Boolean = false, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        notice = ""
        scope.launch {
            try {
                if (withTimeoutOrNull(90_000) { work(); true } != true)
                    notice = t("응답 시간이 길어졌어요. 다시 시도해 주세요.", "That took too long. Please try again.")
            } catch (e: GameModelUnavailable) {
                val base = if (e.readiness == Availability.UNAVAILABLE)
                    t("이 기기에서는 게임을 생성할 Gemini Nano를 사용할 수 없어요.", "Gemini Nano is unavailable on this device.")
                else availabilityLabel(e.readiness, t)
                notice = if (round == null && !useCloud && cloudCreate != null) {
                    "$base " + t("위의 '클라우드 Gemini'를 선택하면 클라우드에서 만들 수 있어요.",
                        "Select 'Cloud Gemini' above to create a game in the cloud.")
                } else base
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice = if (cloudRequest) t("클라우드에서 게임을 받지 못했어요. 연결을 확인하고 다시 시도해 주세요.",
                    "Couldn't create a game in the cloud. Check your connection and try again.")
                else t("기기 모델의 응답을 받지 못했어요. 다시 시도해 주세요.", "Couldn't get an on-device response. Please try again.")
            } finally { busy = false }
        }
    }

    fun createGame() {
        if (theme.isBlank()) return
        runModel(cloudRequest = useCloud) {
            val created = if (useCloud) requireNotNull(cloudCreate)(theme.trim(), t.ko, chosen)
                else createPocketGame(theme.trim(), t.ko, chosen, generate)
            gameArt = (created as? DirectedGame)?.art
            when (val game = (created as? DirectedGame)?.content ?: created) {
                is DirectedGame -> error("Nested director plans are unsupported")
                is PocketCreation.Scenes -> scenes = game.design
                is PocketCreation.Story -> story = game.design
                is PocketCreation.Quiz -> quiz = game.design
                is PocketCreation.Field -> field = game.design
                is PocketCreation.Rules -> authored = game.design
                is PocketCreation.Arcade -> arcade = game.design
                is PocketCreation.Escape -> round = EscapeRound(game.design)
                null -> notice = t("플레이할 수 있는 게임을 만들지 못했어요. 다시 생성해 주세요.",
                    "Couldn't create a playable game. Please try again.")
            }
        }
    }
    LaunchedEffect(Unit) {
        if (initialTheme.isNotBlank() && !asksForCloud) createGame()
        if (asksForCloud && cloudCreate == null)
            notice = t("이 빌드에서는 클라우드 게임 생성이 꺼져 있어요. 기기에서 만들 수 있어요.",
                "Cloud game creation isn't available right now. You can still create a game on this device.")
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(
        usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn,
    )) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(t("미니게임", "Mini-games"), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClose, Modifier.testTag("game_close")) { Text(t("닫기", "Close")) }
                }
                val play = round
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (notice.isNotEmpty()) Text(notice, Modifier.testTag("game_notice"))
                    if (busy) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(if (useCloud && play == null) t("클라우드에서 게임을 만드는 중…", "Designing your game in the cloud…")
                            else if (play == null) t("기기에서 게임을 만드는 중…", "Designing your game on this device…")
                            else t("단서를 살펴보는 중…", "Looking over your clues…"))
                    }
                    val activeArcade = arcade
                    val rules = authored
                    val spatial = field
                    val trivia = quiz
                    val adventure = story
                    val directedScenes = scenes
                    if (directedScenes == null && (trivia != null || rules != null || spatial != null || activeArcade != null || play != null || adventure != null))
                        gameArt?.let { GameSceneArt(it) }
                    if (directedScenes != null) {
                        key(directedScenes) { DirectedSceneGamePlayer(directedScenes, gameArt, t, generate) { scenes = null; notice = "" } }
                    } else if (adventure != null) {
                        key(adventure) { DialogueAdventurePlayer(adventure, t) { story = null; notice = "" } }
                    } else if (trivia != null) {
                        key(trivia) { PocketQuizPlayer(trivia, t) { quiz = null; notice = "" } }
                    } else if (spatial != null) {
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
                        if (cloudCreate != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = !useCloud, onClick = { useCloud = false; notice = "" }, enabled = !busy,
                                    label = { Text(t("기기에서", "On device")) }, modifier = Modifier.testTag("game_local"))
                                FilterChip(selected = useCloud, onClick = { useCloud = true; notice = "" }, enabled = !busy,
                                    label = { Text(t("클라우드 Gemini", "Cloud Gemini")) }, modifier = Modifier.testTag("game_cloud"))
                            }
                        }
                        Text(if (useCloud) t("공유할 가상 게임 설명을 새로 입력하세요. Gemini에는 이 설명과 선택한 장르, 언어만 보내요.",
                            "Describe a fictional game idea to send to Gemini. Only this description, your chosen genre, and your language are sent.")
                            else t("기기의 AI가 주제에 맞춰 퀴즈, 맵 또는 턴제 게임의 규칙을 만들어요.",
                                "On-device AI can write a quiz, design a map, or invent a turn-based game."))
                        FilterChip(selected = chosen == null, enabled = !busy, onClick = { pickedGenre = true; chosen = null; notice = "" },
                            label = { Text(t("AI 자유 제작", "AI's choice")) }, modifier = Modifier.testTag("genre_FREE"))
                        PocketGenre.entries.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                row.forEach { option ->
                                    FilterChip(selected = chosen == option, enabled = !busy,
                                        onClick = { pickedGenre = true; chosen = option; notice = "" },
                                        label = { Text(t(option.ko, option.en)) },
                                        modifier = Modifier.testTag("genre_" + option.name))
                                }
                            }
                        }
                        OutlinedTextField(theme, {
                            val edited = it.take(240)
                            if (useCloud) cloudBrief = edited else localBrief = edited
                            if (!pickedGenre) chosen = requestedPocketControlMode(edited)
                            notice = ""
                        }, enabled = !busy,
                            label = { Text(t("어떤 게임을 만들까요?", "Describe your game")) },
                            placeholder = { Text(t("예: 달 기지의 산소를 아껴 구조 신호를 보내는 게임", "e.g., Send a distress signal before the moon base runs out of oxygen")) },
                            modifier = Modifier.fillMaxWidth().testTag("game_theme"))
                        Button(::createGame, enabled = theme.isNotBlank() && !busy, modifier = Modifier.testTag("game_create")) {
                            Text(if (useCloud) t("Gemini에 보내 게임 만들기", "Create with Gemini") else t("이 주제로 만들기", "Create game"))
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
                            "Inspect objects to find code digits. Find two clues to unlock the next room."))
                        for ((i, clue) in play.game.clues.withIndex()) {
                            if (play.discovered(i)) {
                                Text(clue.objectName + " · " + clue.discovery)
                                Text(t("새겨진 숫자", "Engraved digit:") + " " + play.mark(i), Modifier.testTag("game_digit_$i"))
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
                            label = { Text(t("기기에서 MIRA에게 단서 묻기", "Ask MIRA about the clues (on-device)")) },
                            modifier = Modifier.fillMaxWidth().testTag("game_question"))
                        TextButton({
                            val prompt = play.guidePrompt(question, t.ko)
                            runModel {
                                val answer = generate(prompt).trim()
                                if (answer.isBlank()) notice = t("답을 얻지 못했어요. 다시 물어보세요.", "Couldn't get a hint. Try asking again.")
                                else { guide = answer.take(400); question = "" }
                            }
                        }, enabled = !busy && question.isNotBlank(), modifier = Modifier.testTag("game_ask")) { Text(t("물어보기", "Ask")) }
                        TextButton(onClick = { round = null; code = ""; guide = ""; question = ""; notice = "" }, enabled = !busy) {
                            Text(t("다른 게임 만들기", "Create another game"))
                        }
                    }
                }
            }
        }
    }
}
