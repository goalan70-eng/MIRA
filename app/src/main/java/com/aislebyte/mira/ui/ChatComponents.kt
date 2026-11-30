package com.aislebyte.mira.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.animation.core.*
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aislebyte.mira.rooms.*
import androidx.compose.ui.graphics.graphicsLayer
import com.aislebyte.core.*
import com.aislebyte.mira.horror.HorrorVisualPolicy
import com.aislebyte.mira.horror.HorrorVisualFrame
import kotlinx.coroutines.delay
import kotlin.math.sin

private val ambientEffects = listOf(SceneEffect.HEADER_SHIFT, SceneEffect.TITLE_ROLL,
    SceneEffect.DIVIDER_SLIP, SceneEffect.COMPOSER_ECHO)

@Composable
internal fun rememberAmbientGlitch(state: ChatState, available: Boolean, options: com.aislebyte.mira.horror.HorrorOptions = com.aislebyte.mira.horror.HorrorOptions(),
    random: kotlin.random.Random = kotlin.random.Random.Default): SceneEffect? {
    val glitch = state.loaded && state.data.chatMode == ChatMode.GLITCH
    val turn = state.data.nextTurn
    var due by rememberSaveable(glitch) { mutableLongStateOf(turn) }
    var previous by rememberSaveable(glitch) { mutableStateOf<SceneEffect?>(null) }
    val lastUser = remember(state.data.messages) { state.data.messages.lastOrNull { it.role == Role.USER } }
    val ready = glitch && available && !state.busy && state.effect == null &&
        !HorrorOptOut.requested(lastUser?.text.orEmpty())
    val palette = remember(state.data.intensity, state.directorPreferences.enabled, options) {
        if (state.data.intensity < 2 || state.directorPreferences.enabled) ambientEffects
        else ambientEffects + SceneEffect.enabledEffects.filter { cue ->
            when (cue.illusion) {
                IllusionChannel.TEXT -> options.unicode
                IllusionChannel.SCREEN -> options.atmosphere
                IllusionChannel.SOUND -> options.sound
                null -> false
            }
        }
    }
    var active by remember(glitch, ready, turn, palette) { mutableStateOf<SceneEffect?>(null) }
    LaunchedEffect(glitch, ready, turn, palette) {
        if (!ready || turn < due) return@LaunchedEffect
        delay(400)
        val choices = if (previous == null) ambientEffects else palette
        val selected = choices.filterNot { it == previous }.random(random)
        due = turn + random.nextInt(3, 8)
        previous = selected
        active = selected
        delay(900)
        active = null
    }
    return active
}

private fun Modifier.directedMove(frame: HorrorVisualFrame, surface: SceneSurface, progress: Float): Modifier {
    val move = frame.moves.firstOrNull { it.surface == surface } ?: return this
    return graphicsLayer {
        val weight = move.weight(progress)
        translationX = move.x.dp.toPx() * weight
        translationY = move.y.dp.toPx() * weight
    }
}

@Composable
internal fun ChatHeader(state: ChatState, avatar: AvatarPresentation, frame: HorrorVisualFrame, availability: Availability, t: MiraCopy, accent: Color, setDemo: (Boolean) -> Unit, title: String, rooms: () -> Unit, settings: () -> Unit, exit: () -> Unit, glitch: SceneEffect? = frame.intrusion, menuState: MutableState<Boolean> = remember { mutableStateOf(false) }, sceneProgress: Float = 0f, onNewChat: (() -> Unit)? = null) {
    var modeMenu by menuState
    val headerShift = if (glitch != SceneEffect.HEADER_SHIFT) Modifier else Modifier.testTag("glitch_header_shift").drawWithContent {
        drawContent()
        clipRect(top = size.height * .38f, bottom = size.height * .58f) {
            drawRect(accent.copy(alpha = .25f))
            translate(left = 4.dp.toPx()) { this@drawWithContent.drawContent() }
        }
    }
    val seam = if (glitch != SceneEffect.DIVIDER_SLIP) Modifier else Modifier.testTag("glitch_divider_slip").drawBehind {
        val base = size.height - 1.dp.toPx()
        val raised = base - 4.dp.toPx()
        val ink = accent.copy(alpha = .65f)
        val start = size.width * .28f
        val end = size.width * .67f
        drawLine(ink, Offset(0f, base), Offset(start, base), 1.dp.toPx())
        drawLine(ink, Offset(start, raised), Offset(end, raised), 1.dp.toPx())
        drawLine(ink, Offset(end, base), Offset(size.width, base), 1.dp.toPx())
    }
    val density = LocalDensity.current
    val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val imeOpen = WindowInsets.ime.getBottom(density) > 0
    val compactPortrait = imeOpen || windowHeight < 520.dp || density.fontScale >= 1.35f
    val terminal = LocalAppearanceSettings.current.terminalChat
    val stageHeight = if (compactPortrait) 72.dp else (windowHeight * 0.25f).coerceIn(168.dp, 256.dp)
    val portraitSize = when {
        compactPortrait -> if (terminal) 52.dp else 50.dp
        terminal -> (stageHeight - 28.dp).coerceIn(124.dp, 200.dp)
        // Leaves room under the classic portrait for the full status pill.
        else -> (stageHeight - 62.dp).coerceIn(96.dp, 196.dp)
    }
    val statusDotColor = when {
        state.demo -> accent
        availability == Availability.AVAILABLE -> MiraPalette.Sage
        availability == Availability.DOWNLOADING -> accent.copy(alpha = .7f)
        else -> MiraPalette.Muted.copy(alpha = .55f)
    }
    val aiStatusShort = when {
        state.demo -> t("스크립트 데모", "Scripted demo")
        availability == Availability.AVAILABLE -> t("기기 AI", "On-device AI")
        availability == Availability.DOWNLOADING -> t("기기 AI 준비 중", "Preparing AI")
        else -> t("기기 AI 준비 필요", "AI not ready")
    }
    val statusSummary = if (state.demo) {
        t("스크립트 데모 · 실제 AI 추론 아님", "Scripted demo · no AI inference")
    } else {
        t.modeTitle(state.data.chatMode) + " · " + aiStatusShort
    }
    val headerBg = if (terminal) MiraPalette.Panel else MiraPalette.Ink
    val portraitNode: @Composable () -> Unit = {
        Box(if (glitch == SceneEffect.PORTRAIT_CREEP) Modifier.testTag("portrait_creep") else Modifier) {
            MiraAvatar(state.data.stage, avatar.emotion, avatar.frozen, "MIRA", Modifier.size(portraitSize).sceneAnchor(LayerTarget.AVATAR).sceneLayers(LayerTarget.AVATAR, frame.layers, sceneProgress).directedMove(frame, SceneSurface.AVATAR, sceneProgress).then(
                if (glitch == SceneEffect.PORTRAIT_CREEP) Modifier.clip(CircleShape).drawWithContent {
                    val zoom = 1f + sceneProgress * (.10f + .017f * state.data.nextTurn.coerceIn(1L, 12L))
                    scale(zoom) { this@drawWithContent.drawContent() }
                    drawCircle(Color.Black.copy(alpha = .17f * sceneProgress))
                } else Modifier).testTag("mira_avatar"),
                reducedMotion = !avatar.animate, stateLabel = avatar.state.label(t.ko), terminal = terminal,
                revealEyes = state.data.consent.horror && glitch == SceneEffect.PORTRAIT_CREEP && sceneProgress >= .68f,
                horrorActive = state.data.consent.horror && (avatar.horrorActive ||
                    glitch == SceneEffect.PORTRAIT_CREEP && sceneProgress >= .68f))
            if (frame.intrusion == SceneEffect.PORTRAIT_ABSENCE) {
                Box(Modifier.align(Alignment.CenterEnd).offset(x = 10.dp).size(18.dp)
                    .border(1.dp, MiraPalette.Muted, CircleShape).testTag("director_empty_portrait"))
            }
            if (frame.avatarMark != null) Text(frame.avatarMark, style = MaterialTheme.typography.labelMedium,
                color = MiraPalette.Text, modifier = Modifier.align(Alignment.BottomEnd)
                    .background(MiraPalette.Panel, CircleShape).testTag("director_mark_avatar").clearAndSetSemantics {})
        }
    }
    val titleMenuNode: @Composable (Modifier) -> Unit = { boxModifier ->
        Box(boxModifier, contentAlignment = Alignment.Center) {
            TextButton(
                onClick = { modeMenu = true },
                enabled = state.loaded,
                shape = RoundedCornerShape(if (terminal) 2.dp else 12.dp),
                modifier = Modifier.testTag("mode_button"),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val roll = if (glitch != SceneEffect.TITLE_ROLL) Modifier else Modifier.testTag("glitch_title_roll").drawWithContent {
                        val split = size.height * .42f
                        clipRect(bottom = size.height - split) {
                            translate(top = -split) { this@drawWithContent.drawContent() }
                        }
                        clipRect(top = size.height - split) {
                            translate(top = size.height - split) { this@drawWithContent.drawContent() }
                        }
                    }
                    Text(
                        title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).sceneAnchor(LayerTarget.TITLE).sceneLayers(LayerTarget.TITLE, frame.layers, sceneProgress).directedMove(frame, SceneSurface.TITLE, sceneProgress).then(roll),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = if (terminal) FontFamily.Monospace else MaterialTheme.typography.titleMedium.fontFamily,
                        ),
                        color = MiraPalette.Text,
                    )
                    Icon(MiraIcons.Chevron, null, Modifier.padding(start = 5.dp).size(13.dp), tint = MiraPalette.Muted)
                }
            }
            DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }, containerColor = MiraPalette.Panel) {
                DropdownMenuItem(text = { Column { Text(t("기기 AI", "On-device AI")); Text(availabilityLabel(availability, t), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted) } },
                    leadingIcon = { Icon(MiraIcons.Shield, null, Modifier.size(18.dp)) },
                    trailingIcon = { if (!state.demo) Icon(MiraIcons.Check, t("선택됨", "Selected"), Modifier.size(18.dp)) },
                    onClick = { setDemo(false); modeMenu = false })
                DropdownMenuItem(text = { Column { Text(t("스크립트 데모", "Scripted demo")); Text(t("고정 대사 · 실제 AI 추론 아님", "Preset dialogue · no AI inference"), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted) } },
                    leadingIcon = { Icon(MiraIcons.Spark, null, Modifier.size(18.dp)) },
                    trailingIcon = { if (state.demo) Icon(MiraIcons.Check, t("선택됨", "Selected"), Modifier.size(18.dp)) },
                    onClick = { setDemo(true); modeMenu = false }, modifier = Modifier.testTag("demo_switch"))
                HorizontalDivider(color = MiraPalette.Line)
                Text(if (state.data.consent.history) t("이 기기에만 대화 저장", "Chat saved on this device") else
                    t("대화 저장 꺼짐", "Chat saving off"),
                    style = MaterialTheme.typography.labelMedium, color = MiraPalette.Muted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                DropdownMenuItem(text = { Text(t("앱 나가기", "Exit app")) },
                    leadingIcon = { Icon(MiraIcons.Exit, null, Modifier.size(18.dp)) },
                    onClick = { modeMenu = false; exit() }, modifier = Modifier.testTag("menu_exit"))
            }
        }
    }
    Column(Modifier.fillMaxWidth().background(headerBg).then(seam)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = rooms, modifier = Modifier.size(48.dp).testTag("conversation_rooms_button")) {
                Icon(
                    if (terminal) MiraIcons.Rooms else MiraIcons.Menu,
                    if (terminal) t("대화방", "Chats") else t("채팅 목록 열기", "Open chat list"),
                    Modifier.size(19.dp),
                    tint = MiraPalette.Muted,
                )
            }
            titleMenuNode(Modifier.weight(1f).then(headerShift))
            if (!terminal && onNewChat != null) {
                IconButton(onClick = onNewChat, modifier = Modifier.size(44.dp).testTag("header_new_chat")) {
                    Icon(MiraIcons.Compose, t("새 채팅", "New chat"), Modifier.size(19.dp), tint = MiraPalette.Text.copy(alpha = .78f))
                }
            }
            IconButton(onClick = settings, modifier = Modifier.size(48.dp).testTag("settings_button")) {
                Icon(MiraIcons.Settings, t("설정", "Settings"), Modifier.size(19.dp), tint = if (terminal) MiraPalette.Muted else MiraPalette.Text.copy(alpha = .78f))
            }
        }
        if (terminal) {
            // Pinned ~25% screen terminal monitor pane with large portrait viewport + telemetry stack.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = if (compactPortrait) 4.dp else 6.dp)
                    // Compact panes may grow so a wrapped demo disclaimer is never clipped.
                    .then(if (compactPortrait) Modifier.heightIn(min = stageHeight) else Modifier.height(stageHeight))
                    .background(MiraPalette.Ink, RoundedCornerShape(2.dp))
                    .border(1.dp, MiraPalette.Line.copy(alpha = .85f), RoundedCornerShape(2.dp))
                    .padding(horizontal = if (compactPortrait) 10.dp else 14.dp, vertical = if (compactPortrait) 6.dp else 10.dp)
                    .testTag("terminal_pinned_avatar_pane"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactPortrait) 12.dp else 16.dp),
            ) {
                Box(
                    Modifier
                        .border(1.dp, MiraPalette.Sage.copy(alpha = .5f), RoundedCornerShape(2.dp))
                        .padding(if (compactPortrait) 2.dp else 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    portraitNode()
                }
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (compactPortrait) 3.dp else 6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(7.dp).background(statusDotColor, CircleShape).clearAndSetSemantics {})
                        Text(
                            if (state.demo) "MIRA // DEMO" else "MIRA // LIVE",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MiraPalette.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!compactPortrait) {
                        HorizontalDivider(thickness = .5.dp, color = MiraPalette.Line.copy(alpha = .65f))
                        Text(
                            "mode   : ${t.modeTitle(state.data.chatMode)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MiraPalette.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // The demo disclaimer replaces the engine line and wraps instead of truncating.
                        Text(
                            if (state.demo) statusSummary else "engine : $aiStatusShort",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (state.demo) accent else MiraPalette.Muted,
                            maxLines = if (state.demo) 3 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "> state: ${avatar.state.label(t.ko)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MiraPalette.Sage.copy(alpha = .9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            statusSummary,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (state.demo) accent else MiraPalette.Muted,
                            maxLines = if (state.demo) 3 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            // Pinned ~25% screen editorial companion stage in classic mode; smoothly compacts when IME opens.
            if (compactPortrait) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = stageHeight)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MiraPalette.Card,
                        border = BorderStroke(.5.dp, MiraPalette.Line.copy(alpha = .65f)),
                        modifier = Modifier.testTag("classic_pinned_avatar_bar"),
                    ) {
                        Row(
                            Modifier.padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            portraitNode()
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(Modifier.size(7.dp).background(statusDotColor, CircleShape).clearAndSetSemantics {})
                                    Text(
                                        "MIRA",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = MiraPalette.Text,
                                        maxLines = 1,
                                    )
                                }
                                Text(
                                    statusSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (state.demo) accent else MiraPalette.Muted,
                                    maxLines = if (state.demo) 3 else 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(stageHeight)
                        .background(MiraPalette.Panel.copy(alpha = .42f))
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .testTag("classic_pinned_avatar_bar"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier
                            .size(portraitSize + 10.dp)
                            .background(MiraPalette.Card.copy(alpha = .55f), CircleShape)
                            .border(1.dp, accent.copy(alpha = .24f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        portraitNode()
                    }
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MiraPalette.Card,
                        border = BorderStroke(.5.dp, MiraPalette.Line.copy(alpha = .65f)),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(Modifier.size(7.dp).background(statusDotColor, CircleShape).clearAndSetSemantics {})
                            Text(
                                "MIRA",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MiraPalette.Text,
                                maxLines = 1,
                            )
                            Text("·", style = MaterialTheme.typography.labelSmall, color = MiraPalette.Muted,
                                modifier = Modifier.clearAndSetSemantics {})
                            Text(
                                statusSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.demo) accent else MiraPalette.Muted,
                                maxLines = if (state.demo) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatWelcome(t: MiraCopy, compact: Boolean,
    showStarters: Boolean, pickPhoto: () -> Unit, fillDraft: (String) -> Unit,
    reviewDocument: (() -> Unit)? = null, runCommand: ((String) -> Unit)? = null) {
    val appearance = LocalAppearanceSettings.current
    val terminal = appearance.terminalChat
    val bodyFont = terminalFontFamily(appearance)
    Column(Modifier.fillMaxWidth().padding(top = if (compact) 10.dp else 12.dp, bottom = 14.dp),
        horizontalAlignment = if (terminal) Alignment.Start else Alignment.CenterHorizontally) {
        if (terminal) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "›",
                    color = MiraPalette.Sage,
                    style = (if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge).copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = Modifier.clearAndSetSemantics {},
                )
                Text(
                    t("무슨 이야기를 나눌까요?", "What's on your mind?"),
                    textAlign = TextAlign.Start,
                    style = (if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge).copy(fontFamily = bodyFont),
                    maxLines = 2,
                )
            }
        } else {
            Text(
                t("무슨 이야기를 나눌까요?", "What's on your mind?"),
                textAlign = TextAlign.Center,
                style = (if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge).copy(fontFamily = bodyFont),
                maxLines = 2,
            )
        }
        Text(
            t("대화는 휴대폰에서 처리해요. 클라우드 기능은 선택이에요.", "Private on-device chat. Cloud features are optional."),
            textAlign = if (terminal) TextAlign.Start else TextAlign.Center,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFont),
            color = MiraPalette.Muted,
            modifier = Modifier.padding(top = 6.dp).testTag("welcome_core_value"),
        )
        if (showStarters) {
            FlowRow(Modifier.padding(top = 18.dp).fillMaxWidth(), maxItemsInEachRow = 2,
                horizontalArrangement = Arrangement.spacedBy(10.dp, if (terminal) Alignment.Start else Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Starter(t("오늘 있었던 일 이야기하기", "Talk about my day"), terminal, bodyFont, Modifier.testTag("starter_check_in"), icon = MiraIcons.Chat) {
                    fillDraft(t("오늘 하루를 정리하고 싶어", "I'd like to talk about my day"))
                }
                Starter(t("사진에서 글자 가리기", "Hide text in a photo"), terminal, bodyFont, Modifier.testTag("starter_redact_photo"), icon = MiraIcons.Image, action = pickPhoto)
                if (reviewDocument != null) {
                    Starter(t("문서 민감정보 검토", "Review a document"), terminal, bodyFont, Modifier.testTag("starter_review_document"), icon = MiraIcons.File, action = reviewDocument)
                }
                if (terminal && runCommand != null) {
                    Starter(t("/help 명령어", "/help"), true, bodyFont, Modifier.testTag("starter_terminal_help")) {
                        runCommand("/help")
                    }
                }
            }
        }
    }
}

@Composable
internal fun TerminalCommandBlock(
    entry: TerminalOutputEntry,
    t: MiraCopy,
    onClear: () -> Unit,
) {
    val appearance = LocalAppearanceSettings.current
    val bodyFont = terminalFontFamily(appearance)
    val railColor = if (entry.isError) MiraPalette.Rose.copy(alpha = .75f) else MiraPalette.Sage.copy(alpha = .5f)
    Column(
        Modifier
            .fillMaxWidth()
            .testTag("terminal_command_output"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$ ",
                color = MiraPalette.Sage,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                modifier = Modifier.clearAndSetSemantics {},
            )
            Text(
                entry.command,
                color = MiraPalette.Text,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onClear,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 32.dp).testTag("terminal_output_clear"),
            ) {
                Text(
                    t("지우기", "clear"),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MiraPalette.Muted,
                )
            }
        }
        SelectionContainer(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawLine(railColor, Offset(1.dp.toPx(), 2.dp.toPx()), Offset(1.dp.toPx(), size.height - 2.dp.toPx()), 1.5.dp.toPx())
                }
                .padding(start = 10.dp, top = 2.dp, bottom = 2.dp),
        ) {
            Text(
                entry.lines.joinToString("\n"),
                color = if (entry.isError) MiraPalette.Rose else MiraPalette.Text.copy(alpha = .92f),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = bodyFont,
                    lineHeight = MaterialTheme.typography.bodySmall.fontSize * 1.55f,
                ),
            )
        }
    }
}

@Composable
private fun Starter(label: String, terminal: Boolean, bodyFont: FontFamily, modifier: Modifier = Modifier, icon: ImageVector? = null, action: () -> Unit) {
    OutlinedButton(
        onClick = action,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(if (terminal) 2.dp else 99.dp),
        border = BorderStroke(if (terminal) 1.dp else .8.dp, MiraPalette.Line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (terminal) MiraPalette.Panel else MiraPalette.Ink,
            contentColor = MiraPalette.Text,
        ),
        contentPadding = PaddingValues(horizontal = if (terminal) 12.dp else 16.dp, vertical = 10.dp),
    ) {
        if (terminal) {
            Text(
                "$ ",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                color = MiraPalette.Sage,
                modifier = Modifier.clearAndSetSemantics {},
            )
        } else if (icon != null) {
            Icon(icon, null, Modifier.size(16.dp), tint = MiraPalette.Muted)
            Spacer(Modifier.width(7.dp))
        }
        Text(label, style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFont))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatMessage(
    message: Message, state: ChatState, frame: HorrorVisualFrame, t: MiraCopy,
    saved: Boolean, speaking: Boolean, highlighted: Boolean, retry: (() -> Unit)?,
    read: () -> Unit, showSources: (() -> Unit)?, remember: () -> Unit, projected: String? = null,
    spatialCue: SceneEffect? = null, sceneProgress: Float = 0f,
) {
    val appearance = LocalAppearanceSettings.current
    val terminal = appearance.terminalChat
    val bodyFont = terminalFontFamily(appearance)
    val typography = MaterialTheme.typography.bodyLarge
    val chatBody = typography.copy(fontFamily = bodyFont, lineHeight = typography.fontSize * (if (terminal) 1.55f else 1.72f))
    val user = message.role == Role.USER
    val affected = state.effect?.targetMessageId == message.id
    val context = LocalContext.current
    var copied by remember(message.id) { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1800); copied = false } }
    val display = projected ?: if (affected) HorrorVisualPolicy.render(message.text, frame) else message.text
    val miraRailColor = if (affected) MiraPalette.Rose.copy(alpha = .75f) else MiraPalette.Sage.copy(alpha = .45f)
    Column(
        Modifier.fillMaxWidth().then(if (highlighted) {
            Modifier.background(MiraPalette.Sage.copy(alpha = .12f), RoundedCornerShape(if (terminal) 2.dp else 14.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .testTag("conversation_search_target")
        } else Modifier),
        horizontalAlignment = if (!terminal && user) Alignment.End else Alignment.Start,
    ) {
        if (terminal) {
            Text(
                if (user) t("나 ›", "You ›") else "MIRA ›",
                color = if (user) MiraPalette.Muted else MiraPalette.Sage,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (user) FontWeight.Medium else FontWeight.Bold,
                ),
                modifier = Modifier.padding(bottom = 3.dp),
            )
        } else if (!user) {
            Row(
                Modifier.padding(bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier
                        .size(20.dp)
                        .background(MiraPalette.Elevated, CircleShape)
                        .border(.5.dp, MiraPalette.Line, CircleShape)
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MiraIcons.Spark, null, Modifier.size(11.dp), tint = MiraPalette.Text)
                }
                Text(
                    "MIRA",
                    color = MiraPalette.Text,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
        if (user) {
            if (terminal) {
                Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.Top) {
                    Text(
                        "$ ",
                        color = MiraPalette.Sage,
                        style = chatBody.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                    SelectionContainer(Modifier.weight(1f)) {
                        Text(display, style = chatBody, modifier = Modifier.testTag("message_USER"))
                    }
                }
            } else {
                val bubble = Modifier.padding(start = 52.dp).widthIn(max = 460.dp)
                    .background(MiraPalette.UserBubble, RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                SelectionContainer(bubble) {
                    Text(display, style = chatBody, modifier = Modifier.testTag("message_USER"))
                }
            }
            if (state.data.consent.memory) TextButton(
                onClick = remember,
                enabled = !saved,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MiraPalette.Muted),
                modifier = Modifier.heightIn(min = 34.dp),
            ) {
                Icon(MiraIcons.Bookmark, null, Modifier.size(13.dp)); Spacer(Modifier.width(5.dp)); Text(if (saved) t("기억했어요", "Remembered") else t("기억하기", "Remember"), style = MaterialTheme.typography.labelSmall)
            }
        } else {
            val providerLabel = when {
                message.provider == Provider.SCRIPTED_DEMO -> t("스크립트 데모", "Scripted demo")
                message.provider == Provider.ON_DEVICE && state.demo -> t("기기 AI", "On-device AI")
                else -> null
            }
            if (providerLabel != null) {
                val badgeShape = RoundedCornerShape(if (terminal) 2.dp else 99.dp)
                Surface(
                    color = MiraPalette.Panel,
                    shape = badgeShape,
                    border = BorderStroke(.5.dp, MiraPalette.Line),
                    modifier = Modifier.padding(bottom = 6.dp),
                ) {
                    Text(
                        providerLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = if (terminal) FontFamily.Monospace else MaterialTheme.typography.labelSmall.fontFamily,
                        ),
                        color = MiraPalette.Muted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            .then(if (message.provider == Provider.SCRIPTED_DEMO) Modifier.testTag("provider_SCRIPTED_DEMO") else Modifier),
                    )
                }
            }
            val replyWidth = if (terminal) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().padding(end = 8.dp)
            val replyShape = if (terminal) RoundedCornerShape(2.dp) else RoundedCornerShape(16.dp)
            Surface(
                color = if (affected) MiraPalette.Panel else Color.Transparent,
                shape = replyShape,
                modifier = replyWidth.then(when (spatialCue) {
                    SceneEffect.TYPE_LURCH -> Modifier.testTag("type_lurch")
                    SceneEffect.STYLE_ECHO -> if (projected != null) Modifier.testTag("style_echo") else Modifier
                    SceneEffect.ACROSTIC_REPLY -> Modifier.testTag("acrostic_reply")
                    SceneEffect.BUBBLE_DRIFT -> Modifier.testTag("bubble_drift").padding(start = (80f * sceneProgress).dp)
                    else -> Modifier
                }),
            ) {
                Row(
                    modifier = if (terminal) {
                        Modifier.drawBehind {
                            drawLine(miraRailColor, Offset(1.dp.toPx(), 2.dp.toPx()), Offset(1.dp.toPx(), size.height - 2.dp.toPx()), 1.5.dp.toPx())
                        }.padding(start = 10.dp, end = if (affected) 10.dp else 0.dp, top = 2.dp, bottom = 2.dp)
                    } else if (affected) {
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    } else {
                        Modifier.padding(vertical = 2.dp)
                    },
                    verticalAlignment = Alignment.Bottom,
                ) {
                    val useCodeBlocks = !affected && projected == null && hasRichMarkdownBlock(display)
                    if (useCodeBlocks) {
                        MarkdownMessageBody(
                            text = display,
                            style = chatBody,
                            terminal = terminal,
                            t = t,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("message_MIRA")
                                .semantics { text = AnnotatedString(message.text) },
                        )
                    } else {
                        SelectionContainer(Modifier.weight(1f, fill = false)) {
                            val codeBg = MiraPalette.Elevated
                            val codeFg = MiraPalette.Text
                            val mdAccent = if (terminal) MiraPalette.Sage else MiraPalette.Muted
                            val rendered = remember(display, affected, projected, codeBg, codeFg, mdAccent) {
                                if (!affected && projected == null) {
                                    renderInlineMarkdown(display, codeBg, codeFg, mdAccent)
                                } else {
                                    AnnotatedString(display)
                                }
                            }
                            val label: @Composable () -> Unit = {
                                val lurch = spatialCue == SceneEffect.TYPE_LURCH
                                val scale = if (!lurch) 1f else if (sceneProgress < .70f) 1f - sceneProgress * .45f else 1.55f
                                var endpoint by remember(message.id, rendered) { mutableStateOf<Offset?>(null) }
                                Text(rendered, onTextLayout = { layout ->
                                    if (rendered.isNotEmpty()) endpoint = layout.getBoundingBox(rendered.lastIndex).center
                                }, color = when {
                                    affected && frame.intrusion == SceneEffect.REPLY_VOID -> Color.Transparent
                                    lurch && sceneProgress < .70f -> MiraPalette.Muted
                                    else -> Color.Unspecified
                                }, style = chatBody.copy(fontSize = chatBody.fontSize * scale, lineHeight = chatBody.lineHeight * scale),
                                    modifier = (if (affected) Modifier.sceneAnchor(LayerTarget.REPLY, endpoint).sceneLayers(LayerTarget.REPLY, frame.layers, sceneProgress).directedMove(frame, SceneSurface.REPLY, sceneProgress) else Modifier)
                                        .testTag("message_MIRA").clearAndSetSemantics { text = AnnotatedString(message.text) })
                            }
                            if (projected != null || (affected && frame.intrusion == SceneEffect.IME_UNSETTLED)) DisableSelection { label() } else label()
                        }
                    }
                    if (affected && frame.replyMark != null) Text(frame.replyMark, style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.testTag("director_mark_reply").clearAndSetSemantics {})
                }
            }
            if (affected && (frame.intrusion == SceneEffect.STRAY_TYPING || frame.intrusion == SceneEffect.DOT_ARRIVAL)) {
                Surface(Modifier.align(Alignment.End).padding(top = 5.dp).testTag("director_stray_typing").clearAndSetSemantics {},
                    color = MiraPalette.UserBubble, shape = RoundedCornerShape(14.dp)) {
                    Text(if (frame.intrusion == SceneEffect.DOT_ARRIVAL) "··" else "···", Modifier.padding(horizontal = 14.dp, vertical = 4.dp), color = MiraPalette.Text)
                }
            }
            if (affected && frame.secondBubble != null) {
                Surface(
                    modifier = Modifier.padding(top = 5.dp, start = 12.dp)
                        .testTag(when {
                            state.effect?.envelope?.proposal?.scene?.glyphPath != null -> "director_mark_bubble"
                            frame.secondBubble.isEmpty() -> "horror_empty_bubble"
                            frame.secondBubble == "···" -> "horror_second_typing"
                            else -> "horror_second_greeting"
                        }).clearAndSetSemantics {},
                    color = MiraPalette.Panel, shape = RoundedCornerShape(12.dp),
                ) {
                    // Keep the bubble in place when the typing marks disappear, including at large font sizes.
                    Box(Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 26.dp)
                        .padding(horizontal = 12.dp, vertical = 5.dp), contentAlignment = Alignment.Center) {
                        Text(frame.secondBubble.ifEmpty { "···" }, style = MaterialTheme.typography.bodyMedium,
                            color = if (frame.secondBubble.isEmpty()) Color.Transparent else MiraPalette.Muted)
                    }
                }
            }
            FlowRow(
                Modifier.padding(top = 0.dp, start = if (terminal) 4.dp else 0.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    val clip = ClipData.newPlainText("MIRA", message.text)
                    if (Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                    copied = true
                }, modifier = Modifier.size(48.dp).testTag("copy_response").semantics { if (copied) liveRegion = LiveRegionMode.Polite }) {
                    Icon(
                        if (copied) MiraIcons.Check else MiraIcons.Copy,
                        if (copied) t("답변 복사 완료", "Response copied") else t("답변 복사", "Copy response"),
                        Modifier.size(16.dp),
                        tint = if (copied) MiraPalette.Sage else MiraPalette.Muted.copy(alpha = .68f),
                    )
                }
                if (copied) {
                    Text(
                        t("복사됨", "Copied"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = if (terminal) FontFamily.Monospace else MaterialTheme.typography.labelSmall.fontFamily,
                        ),
                        color = MiraPalette.Sage,
                        modifier = Modifier.padding(end = 6.dp).clearAndSetSemantics {},
                    )
                }
                IconButton(onClick = read, enabled = !state.busy && state.effect == null, modifier = Modifier.size(48.dp).testTag("read_response")) {
                    Icon(if (speaking) MiraIcons.Stop else MiraIcons.Speaker, if (speaking) t("읽기 중단", "Stop reading") else t("답변 읽어주기", "Read response aloud"), Modifier.size(16.dp), tint = if (speaking) MiraPalette.Sage else MiraPalette.Muted.copy(alpha = .68f))
                }
                if (retry != null) ReplyRetryButton(t, retry)
                if (showSources != null) TextButton(onClick = showSources, modifier = Modifier.testTag("memory_sources")) {
                    Icon(MiraIcons.Bookmark, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(t("기억 출처", "Memory sources"), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
internal fun ReplyRetryButton(t: MiraCopy, retry: () -> Unit) {
    TextButton(onClick = retry, modifier = Modifier.testTag("retry_reply")) { Text(t("다시 답변", "Try again")) }
}

@Composable
internal fun PreparingResponse(demo: Boolean, interaction: InteractionPhase, reducedMotion: Boolean, t: MiraCopy, accent: Color, strange: Boolean) {
    val appearance = LocalAppearanceSettings.current
    val terminal = appearance.terminalChat
    val bodyFont = terminalFontFamily(appearance)
    var delayed by remember(strange) { mutableStateOf(false) }
    LaunchedEffect(strange) { if (strange) { delay(10_000); delayed = true } }
    val statusText = if (delayed) t("누군가 아직 입력 중…", "Someone is still typing…") else when (interaction) {
        InteractionPhase.PLANNING -> if (demo) t("스크립트 데모 이야기 준비 중", "Preparing scripted demo story") else t("이야기 흐름을 준비 중", "Preparing a story beat")
        InteractionPhase.REACTING -> t("MIRA의 반응을 준비 중", "Preparing MIRA's reaction")
        else -> if (demo) t("데모 응답 준비 중", "Preparing a demo response") else t("답변을 준비하고 있어요", "Preparing a response")
    }
    Row(Modifier.testTag("response_preparing").semantics { contentDescription = t("응답 준비 중", "Preparing a response") }, verticalAlignment = Alignment.CenterVertically) {
        if (terminal) {
            TerminalSpinner(reducedMotion, accent)
            Spacer(Modifier.width(8.dp))
            Text(statusText, style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFont), color = MiraPalette.Muted)
        } else {
            val progress = if (reducedMotion) 0f else {
                val transition = rememberInfiniteTransition(label = "response preparation")
                val value by transition.animateFloat(0f, 6.283f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "preparation dots")
                value
            }
            Icon(MiraIcons.Spark, null, Modifier.size(17.dp), tint = accent); Spacer(Modifier.width(10.dp))
            Text(statusText, style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            Spacer(Modifier.width(8.dp))
            repeat(3) { index -> Box(Modifier.padding(horizontal = 2.dp).size(4.dp).background(accent.copy(alpha = (.35f + .65f * ((sin(progress - index * 1.1f) + 1f) / 2f))), CircleShape)) }
        }
    }
}

@Composable
internal fun ChatComposer(
    input: String,
    onChange: (String) -> Unit,
    state: ChatState,
    t: MiraCopy,
    send: () -> Unit,
    cancel: () -> Unit,
    voice: () -> Unit,
    attachment: ChatAttachment? = null,
    attachmentFeedback: String? = null,
    onAttachImage: (() -> Unit)? = null,
    onRemoveImage: () -> Unit = {},
    onReviewDocument: (() -> Unit)? = null,
    onDuplicatePhotos: (() -> Unit)? = null,
    onPersonPhotos: (() -> Unit)? = null,
    onAttachDocument: (() -> Unit)? = null,
    onCaptureLibrary: (() -> Unit)? = null,
    onPhotoQuiz: (() -> Unit)? = null,
    onPocketGame: (() -> Unit)? = null,
    onRelay: (() -> Unit)? = null,
    onRunCommand: ((String) -> Unit)? = null,
    hasCommandHistory: Boolean = false,
    onRecallHistory: (() -> Unit)? = null,
    echo: Boolean = false,
    draftProjection: String? = null,
) {
    val appearance = LocalAppearanceSettings.current
    val largeText = LocalDensity.current.fontScale * appearance.fontSizePercent / 100f >= 1.3f
    val terminal = appearance.terminalChat
    val bodyFont = terminalFontFamily(appearance)
    val redactingPhoto = input.isBlank() && attachment is ChatAttachment.Photo
    val documentAttached = attachment is ChatAttachment.Document
    val editor: @Composable (Modifier) -> Unit = { modifier ->
        BasicTextField(
            value = input, onValueChange = onChange, enabled = state.loaded,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MiraPalette.Text, fontFamily = bodyFont),
            cursorBrush = SolidColor(MiraPalette.Sage), maxLines = if (largeText) 2 else 5,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            modifier = modifier.heightIn(min = 48.dp).sceneAnchor(LayerTarget.INPUT).testTag("chat_input")
                .semantics { contentDescription = t("미라에게 메시지 보내기", "Message MIRA") },
            decorationBox = { field ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (terminal) Text("❯", color = MiraPalette.Sage,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(end = 8.dp).clearAndSetSemantics {})
                    Box(Modifier.weight(1f).padding(start = if (terminal) 0.dp else 8.dp, top = 9.dp, bottom = 9.dp), contentAlignment = Alignment.CenterStart) {
                        if (input.isEmpty()) Text(t("미라에게 메시지 보내기", "Message MIRA"),
                            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = bodyFont), color = MiraPalette.Muted)
                        field()
                        if (draftProjection != null) Box(Modifier.matchParentSize().background(MiraPalette.Panel)
                            .testTag("phantom_draft").clearAndSetSemantics {}, contentAlignment = Alignment.CenterStart) {
                            Text(draftProjection, color = MiraPalette.Text, maxLines = 2, fontFamily = bodyFont)
                        }
                    }
                }
            },
        )
    }
    val tools: @Composable () -> Unit = {
        if (onAttachImage != null || onAttachDocument != null || onReviewDocument != null || onDuplicatePhotos != null || onPersonPhotos != null || onCaptureLibrary != null || onPhotoQuiz != null || onPocketGame != null || onRelay != null) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { expanded = true }, enabled = state.loaded,
                    modifier = Modifier.size(48.dp).testTag("chat_tools")) {
                    Icon(MiraIcons.Plus, t("첨부 및 도구", "Attachments and tools"),
                        Modifier.size(21.dp), tint = MiraPalette.Muted)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
                    containerColor = MiraPalette.Panel) {
                    if (onAttachImage != null) DropdownMenuItem(
                        text = { Text(t("가리기용 이미지 첨부", "Attach an image to redact")) },
                        leadingIcon = { Icon(MiraIcons.Image, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onAttachImage() },
                        modifier = Modifier.testTag("chat_attach_image"),
                    )
                    if (onAttachDocument != null) DropdownMenuItem(
                        text = { Text(t("문서 첨부 (PDF·TXT)", "Attach a document (PDF or TXT)")) },
                        leadingIcon = { Icon(MiraIcons.File, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onAttachDocument() },
                        modifier = Modifier.testTag("chat_attach_document"),
                    )
                    if (onReviewDocument != null) DropdownMenuItem(
                        text = { Text(t("보안 문서 검토", "Review a secure document")) },
                        leadingIcon = { Icon(MiraIcons.Shield, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onReviewDocument() },
                        modifier = Modifier.testTag("chat_open_secure_document"),
                    )
                    val hasAttach = onAttachImage != null || onAttachDocument != null || onReviewDocument != null
                    val hasTools = onRelay != null || onPhotoQuiz != null || onPocketGame != null || onCaptureLibrary != null || onDuplicatePhotos != null || onPersonPhotos != null
                    if (hasAttach && hasTools) HorizontalDivider(color = MiraPalette.Line.copy(alpha = .6f))
                    if (onRelay != null) DropdownMenuItem(
                        text = { Text(t("AI 답변 교차 검토", "Cross-check AI answers")) },
                        leadingIcon = { Icon(MiraIcons.Rooms, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onRelay() }, modifier = Modifier.testTag("chat_open_relay"),
                    )
                    if (onPhotoQuiz != null) DropdownMenuItem(
                        text = { Text(t("사진 추억 퀴즈", "Photo memory quiz")) },
                        leadingIcon = { Icon(MiraIcons.Quiz, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onPhotoQuiz() },
                        modifier = Modifier.testTag("chat_open_photo_quiz"),
                    )
                    if (onPocketGame != null) DropdownMenuItem(
                        text = { Text(t("미니게임 만들기", "Create a mini-game")) },
                        leadingIcon = { Icon(MiraIcons.Game, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onPocketGame() },
                        modifier = Modifier.testTag("chat_open_game"),
                    )
                    if (onCaptureLibrary != null) DropdownMenuItem(
                        text = { Text(t("사진·캡처 보관함", "Saved photos & screenshots")) },
                        leadingIcon = { Icon(MiraIcons.Folder, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onCaptureLibrary() },
                        modifier = Modifier.testTag("chat_open_captures"),
                    )
                    if (onPersonPhotos != null) DropdownMenuItem(
                        text = { Text(t("인물 사진 정리", "Find photos of a person")) },
                        onClick = { expanded = false; onPersonPhotos() },
                        modifier = Modifier.testTag("chat_open_person_photos"),
                    )
                    if (onDuplicatePhotos != null) DropdownMenuItem(
                        text = { Text(t("중복 사진 정리", "Duplicate photos")) },
                        leadingIcon = { Icon(MiraIcons.Copy, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onDuplicatePhotos() },
                        modifier = Modifier.testTag("chat_open_duplicate_photos"),
                    )
                }
            }
        }
    }
    val actions: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (terminal && hasCommandHistory && onRecallHistory != null) {
                IconButton(
                    onClick = onRecallHistory,
                    enabled = state.loaded,
                    modifier = Modifier.size(44.dp).testTag("terminal_history_prev"),
                ) {
                    Text(
                        "↑",
                        color = MiraPalette.Sage,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                        modifier = Modifier.semantics { contentDescription = t("이전 명령어 불러오기", "Recall previous command") },
                    )
                }
            }
            if (state.busy) {
                IconButton(onClick = cancel, modifier = Modifier.size(48.dp).testTag("cancel_button")) {
                    Icon(MiraIcons.Stop, t("응답 취소", "Cancel response"), Modifier.size(20.dp), tint = MiraPalette.Rose)
                }
            } else {
                IconButton(onClick = voice, enabled = state.loaded, modifier = Modifier.size(48.dp).testTag("open_voice")) {
                    Icon(MiraIcons.Mic, t("음성 대화", "Voice chat"), Modifier.size(21.dp), tint = MiraPalette.Muted)
                }
            }
            FilledIconButton(
                onClick = send,
                enabled = state.acceptsChatMessage && (input.isNotBlank() || attachment != null),
                shape = if (terminal) RoundedCornerShape(2.dp) else CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MiraPalette.Sage,
                    contentColor = MiraPalette.Ink,
                    disabledContainerColor = if (terminal) MiraPalette.Elevated else MiraPalette.Line.copy(alpha = .7f),
                    disabledContentColor = MiraPalette.Muted,
                ),
                modifier = if (terminal) Modifier.size(48.dp).testTag("send_button")
                    else Modifier.size(48.dp).padding(5.dp).testTag("send_button"),
            ) {
                val label = when {
                    redactingPhoto -> t("가리기 편집 열기", "Open redaction editor")
                    documentAttached -> t("첨부 문서 검토", "Review attached document")
                    state.busy -> t("추가 메시지 보내기", "Send follow-up")
                    else -> t("전송", "Send")
                }
                Icon(if (redactingPhoto || documentAttached) MiraIcons.Shield else MiraIcons.Send, label, Modifier.size(if (terminal) 20.dp else 18.dp))
            }
        }
    }
    val counter: @Composable () -> Unit = {
        if (input.length >= 900) Text("${input.length} / 1000", Modifier.testTag("draft_counter"),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = if (terminal) FontFamily.Monospace else MaterialTheme.typography.labelSmall.fontFamily),
            color = if (input.length == 1000) MiraPalette.Rose else MiraPalette.Muted)
    }
    val commandSuggestions = remember(terminal, attachment, input) {
        if (terminal && attachment == null) suggestTerminalCommands(input) else emptyList()
    }
    Column(
        Modifier.fillMaxWidth()
            .background(if (terminal) MiraPalette.Panel else MiraPalette.Ink)
            .then(
                if (terminal) {
                    val topRule = if (input.isNotBlank()) MiraPalette.Sage.copy(alpha = .75f) else MiraPalette.Line
                    Modifier.drawBehind {
                        drawLine(topRule, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                    }.padding(horizontal = 6.dp, vertical = 4.dp)
                } else {
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp)
                },
            ),
    ) {
        if (commandSuggestions.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MiraPalette.Elevated, RoundedCornerShape(2.dp))
                    .border(.5.dp, MiraPalette.Line, RoundedCornerShape(2.dp))
                    .padding(vertical = 4.dp)
                    .testTag("terminal_command_suggestions"),
            ) {
                commandSuggestions.forEach { spec ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                val hasArgs = spec.argsEn.isNotEmpty()
                                if (!hasArgs && onRunCommand != null) {
                                    onRunCommand(spec.slash)
                                } else {
                                    onChange(spec.slash + " ")
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                            .testTag("terminal_suggest_${spec.name}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            spec.usage(t.ko),
                            color = MiraPalette.Sage,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(min = 84.dp),
                        )
                        Text(
                            spec.summary(t.ko),
                            color = MiraPalette.Muted,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFont),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        val echoTint = MiraPalette.Sage.copy(alpha = .55f)
        val echoBorder = if (!echo) Modifier else Modifier.testTag("glitch_composer_echo").drawBehind {
            drawRoundRect(echoTint, topLeft = Offset(3.dp.toPx(), (-3).dp.toPx()),
                cornerRadius = CornerRadius((if (terminal) 0.dp else 14.dp).toPx()), size = size, style = Stroke(1.dp.toPx()))
        }
        Surface(
            modifier = echoBorder,
            color = if (terminal) MiraPalette.Panel else MiraPalette.Elevated,
            border = if (terminal) null else BorderStroke(
                if (input.isNotBlank()) 1.dp else .5.dp,
                if (input.isBlank()) MiraPalette.Line else MiraPalette.Sage.copy(alpha = .4f),
            ),
            shape = RoundedCornerShape(if (terminal) 0.dp else 26.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(4.dp)) {
                if (attachment != null) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp).testTag("chat_attachment"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (attachment is ChatAttachment.Photo) ChatPhotoPreview(attachment.uri, t, terminal)
                        else Icon(MiraIcons.Shield, null, Modifier.size(18.dp), tint = MiraPalette.Sage)
                        Text(
                            if (documentAttached) t("보안 검토용 문서", "Document for secure review")
                            else t("개인정보 가리기용 사진", "Photo for redaction"),
                            Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                        )
                        IconButton(onClick = onRemoveImage, modifier = Modifier.size(48.dp).testTag("chat_attachment_remove")) {
                            Icon(MiraIcons.Close, t("첨부 취소", "Remove attachment"), Modifier.size(18.dp))
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (largeText || maxWidth < 300.dp) {
                        Column {
                            editor(Modifier.fillMaxWidth().padding(horizontal = 12.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                tools()
                                Spacer(Modifier.weight(1f))
                                Box(Modifier.padding(horizontal = 4.dp)) { counter() }
                                actions()
                            }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                            tools()
                            Column(Modifier.weight(1f).align(Alignment.CenterVertically).padding(start = 4.dp, end = 6.dp)) {
                                editor(Modifier.fillMaxWidth())
                                counter()
                            }
                            actions()
                        }
                    }
                }
            }
        }
        attachmentFeedback?.let {
            Text(it, Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = MiraPalette.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}
