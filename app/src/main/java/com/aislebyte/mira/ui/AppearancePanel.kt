package com.aislebyte.mira.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aislebyte.core.ChatMode
import com.aislebyte.core.Emotion
import kotlinx.coroutines.delay
import com.aislebyte.core.ChatState
import com.aislebyte.core.Language
import com.aislebyte.mira.MiraViewModel
import com.aislebyte.mira.appearance.*
import kotlin.math.roundToInt

@Composable
private fun GlitchPreview(state: ChatState, t: MiraCopy, setMode: (ChatMode) -> Unit) {
    var playing by remember { mutableStateOf(false) }
    var seen by remember { mutableStateOf(false) }
    var fadingOut by remember { mutableStateOf(false) }
    val reduceMotion = AvatarMotionPolicy.reduceMotion(LocalAppearanceSettings.current.reduceMotion, rememberSystemAnimationsEnabled())
    LaunchedEffect(playing) {
        if (playing) {
            delay(2600)
            fadingOut = true
            delay(400)
            playing = false
            seen = true
        }
    }
    val ghostAlpha by animateFloatAsState(if (playing && !fadingOut) .30f else 0f, tween(350), label = "portrait afterimage")
    val glitch = state.data.chatMode == ChatMode.GLITCH
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
                if (playing) MiraAvatar(state.data.stage, Emotion.CALM, true, "", Modifier.offset(x = 12.dp)
                    .size(56.dp).alpha(if (reduceMotion) .3f else ghostAlpha)
                    .testTag("preview_afterimage").clearAndSetSemantics {}, reducedMotion = true, terminal = LocalAppearanceSettings.current.terminalChat)
                MiraAvatar(state.data.stage, Emotion.CALM, true, "MIRA", Modifier.size(56.dp), reducedMotion = true, terminal = LocalAppearanceSettings.current.terminalChat)
            }
            TextButton(onClick = { fadingOut = false; playing = true }, enabled = !playing,
                modifier = Modifier.testTag("preview_glitch")) {
                Text(if (playing) t("미리보기 재생 중", "Preview playing") else t("글리치 3초 미리보기", "Preview glitch for 3 seconds"))
            }
        }
        if (seen || glitch) {
            Text(t("대화 원문은 유지되며 가끔 화면만 어긋났다 돌아와요.",
                "MIRA replies as usual; only the interface briefly glitches."),
                style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            TextButton(onClick = { setMode(if (glitch) ChatMode.NORMAL else ChatMode.GLITCH) },
                enabled = state.loaded && !playing, modifier = Modifier.testTag("preview_toggle_glitch")) {
                Text(if (glitch) t("일반 모드로 돌아가기", "Return to normal mode") else t("글리치 모드 켜기", "Enable glitch mode"))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppearanceSettingsContent(state: ChatState, vm: MiraViewModel) {
    val t = MiraCopy(state.data.language == Language.KO)
    val appearance = LocalAppearanceSettings.current
    val failed by vm.appearanceSaveFailed.collectAsStateWithLifecycle()
    var hex by remember { mutableStateOf(appearance.backgroundHex) }
    var size by remember { mutableFloatStateOf(appearance.fontSizePercent.toFloat()) }
    LaunchedEffect(appearance.backgroundHex) { hex = appearance.backgroundHex }
    LaunchedEffect(appearance.fontSizePercent) { size = appearance.fontSizePercent.toFloat() }
    val normalized = AppearancePolicy.normalizeHex(hex)
    val cardShape = RoundedCornerShape(if (appearance.terminalChat) 4.dp else 16.dp)
    val cardBorder = BorderStroke(.5.dp, MiraPalette.Line.copy(alpha = .5f))
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(shape = cardShape, color = MiraPalette.Card, border = cardBorder, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(t("대화 화면", "Chat layout"), style = MaterialTheme.typography.titleSmall)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(false, true).forEachIndexed { index, terminal ->
                            SegmentedButton(
                                selected = appearance.terminalChat == terminal,
                                onClick = { vm.setTerminalChat(terminal) },
                                shape = SegmentedButtonDefaults.itemShape(index, 2),
                                modifier = Modifier.testTag(if (terminal) "layout_terminal" else "layout_chat"),
                            ) { Text(if (terminal) t("터미널", "Terminal") else t("일반 채팅", "Classic chat")) }
                        }
                    }
                    EditorThemeSelector(appearance, t, vm::setEditorTheme)
                    GlitchPreview(state, t, vm::setChatMode)
                }
            }
            Surface(shape = cardShape, color = MiraPalette.Card, border = cardBorder, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(t("글꼴·배경 조합", "Font and background presets"), style = MaterialTheme.typography.labelMedium, color = MiraPalette.Sage)
                    AppearanceStyle.entries.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { style ->
                                StyleCard(style, appearance, t, Modifier.weight(1f)) { vm.setAppearanceStyle(style) }
                            }
                        }
                    }
                    Text(if (appearance.editorTheme != null) t("글꼴과 글자 크기는 따로 조정할 수 있어요.", "Font and text size can be adjusted separately.") else if (AppearanceStyle.entries.any { it.matches(appearance) }) t("아래에서 세부 설정을 더 조정할 수 있어요.", "Fine-tune your look below.") else t("직접 조정한 스타일을 사용 중이에요.", "Using your custom combination."),
                        style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted, modifier = Modifier.testTag("appearance_style_status"))
                    HorizontalDivider(thickness = .5.dp, color = MiraPalette.Line.copy(alpha = .5f))
                    Text(t("글꼴", "FONT"), style = MaterialTheme.typography.labelMedium, color = MiraPalette.Sage)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FontChoice.entries.forEach { font ->
                            val family = when (font) { FontChoice.SANS -> FontFamily.SansSerif; FontChoice.SERIF -> FontFamily.Serif; FontChoice.MONO -> FontFamily.Monospace }
                            FilterChip(selected = appearance.font == font, onClick = { vm.setFont(font) }, modifier = Modifier.weight(1f).testTag("font_${font.name}"),
                                label = { Text(when (font) { FontChoice.SANS -> t("고딕", "Sans"); FontChoice.SERIF -> t("명조", "Serif"); FontChoice.MONO -> t("고정폭", "Mono") }, fontFamily = family) })
                        }
                    }
                    Text(t("기기 내장 글꼴을 사용해요.", "Uses built-in device fonts."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("글자 크기", "TEXT SIZE"), style = MaterialTheme.typography.labelMedium, color = MiraPalette.Sage, modifier = Modifier.weight(1f))
                        OutlinedIconButton(onClick = { vm.adjustFontSize(-5) }, enabled = appearance.fontSizePercent > 90, modifier = Modifier.testTag("font_smaller")) { Text("−", style = MaterialTheme.typography.titleMedium) }
                        Text("${size.roundToInt()}%", Modifier.padding(horizontal = 10.dp).testTag("font_size_value"), style = MaterialTheme.typography.labelLarge)
                        OutlinedIconButton(onClick = { vm.adjustFontSize(5) }, enabled = appearance.fontSizePercent < 140, modifier = Modifier.testTag("font_larger")) { Text("+", style = MaterialTheme.typography.titleMedium) }
                    }
                    Slider(value = size, onValueChange = { size = it }, onValueChangeFinished = { vm.setFontSize(size.roundToInt()) }, valueRange = 90f..140f, steps = 9, modifier = Modifier.testTag("font_size_slider"))
                    HorizontalDivider(thickness = .5.dp, color = MiraPalette.Line.copy(alpha = .5f))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(t("모션 감소", "Reduce motion"), style = MaterialTheme.typography.titleSmall)
                            Text(t("움직임과 왜곡을 줄여요. 기기 설정도 반영해요.", "Reduces motion and distortion. Follows system setting too."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                        }
                        Switch(checked = appearance.reduceMotion, onCheckedChange = vm::setReduceMotion, colors = MiraPalette.switchColors(), modifier = Modifier.testTag("reduce_motion").semantics { contentDescription = t("모션 감소", "Reduce motion") })
                    }
                }
            }
            Surface(shape = cardShape, color = MiraPalette.Card, border = cardBorder, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(t("배경색", "BACKGROUND"), style = MaterialTheme.typography.labelMedium, color = MiraPalette.Sage)
                    BackgroundPreset.entries.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { preset ->
                                val chosen = appearance.editorTheme == null && appearance.backgroundHex == preset.hex
                                val colors = remember(preset) { AppearancePolicy.colors(AppearanceSettings(backgroundHex = preset.hex)) }
                                Surface(onClick = { vm.setBackground(preset.hex) }, color = MiraPalette.Elevated, shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(if (chosen) 2.dp else 1.dp, if (chosen) MiraPalette.Sage else MiraPalette.Line),
                                    modifier = Modifier.weight(1f).semantics { selected = chosen }.testTag("background_${preset.name}")) {
                                    Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Surface(color = Color(colors.background), contentColor = Color(colors.text), shape = CircleShape, modifier = Modifier.size(34.dp), border = BorderStroke(1.dp, Color(colors.line))) {
                                            Box(contentAlignment = Alignment.Center) { if (chosen) Icon(MiraIcons.Spark, null, Modifier.size(16.dp)) }
                                        }
                                        Spacer(Modifier.height(7.dp)); Text(backgroundName(preset, t), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    Text(t("원하는 색 직접 입력", "CUSTOM COLOR"), style = MaterialTheme.typography.labelMedium, color = MiraPalette.Sage)
                    OutlinedTextField(value = hex, onValueChange = { if (it.length <= 7) hex = it }, singleLine = true,
                        label = { Text(t("HEX 색상", "HEX color")) }, placeholder = { Text("#13212D") }, isError = normalized == null,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        supportingText = { Text(if (normalized == null) t("#RRGGBB 6자리 형식", "Use #RRGGBB format") else t("글자색은 자동으로 맞춰져요.", "Text contrast adjusts automatically.")) },
                        modifier = Modifier.fillMaxWidth().testTag("background_hex"), shape = RoundedCornerShape(14.dp))
                    Button(onClick = { normalized?.let(vm::setBackground) }, enabled = normalized != null && (normalized != appearance.backgroundHex || appearance.editorTheme != null), modifier = Modifier.fillMaxWidth().testTag("apply_background"), shape = RoundedCornerShape(13.dp)) { Text(t("배경색 적용", "Apply background")) }
                }
            }
            if (failed) Text(t("설정을 저장하지 못했어요. 다시 시도해 주세요.", "Couldn't save appearance. Please try again."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Rose)
            Spacer(Modifier.height(10.dp))
        }
        TextButton(onClick = { hex = AppearanceSettings().backgroundHex; vm.resetAppearance() }, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("reset_appearance")) { Text(t("기본 화면으로 복원", "Restore default appearance")) }
    }
}

@Composable
private fun StyleCard(style: AppearanceStyle, current: AppearanceSettings, t: MiraCopy, modifier: Modifier, apply: () -> Unit) {
    val chosen = style.matches(current)
    val title = when (style) {
        AppearanceStyle.CLASSIC -> t("기본 다크", "Classic dark")
        AppearanceStyle.PAPER -> t("따뜻한 종이", "Warm paper")
        AppearanceStyle.SAGE -> t("편안한 세이지", "Soft sage")
        AppearanceStyle.NIGHT -> t("고요한 밤", "Quiet night")
    }
    FilterChip(selected = chosen, onClick = apply, modifier = modifier.testTag("style_${style.name}"),
        label = { Text(title) }, leadingIcon = {
            Surface(color = Color(AppearancePolicy.argb(style.backgroundHex)), shape = CircleShape,
                border = BorderStroke(1.dp, MiraPalette.Muted), modifier = Modifier.size(16.dp)) {}
        })
}

private fun backgroundName(preset: BackgroundPreset, t: MiraCopy): String = when (preset) {
    BackgroundPreset.INK -> t("잉크", "Ink")
    BackgroundPreset.NAVY -> t("네이비", "Navy")
    BackgroundPreset.FOREST -> t("포레스트", "Forest")
    BackgroundPreset.PLUM -> t("플럼", "Plum")
    BackgroundPreset.CREAM -> t("크림", "Cream")
    BackgroundPreset.WHITE -> t("화이트", "White")
}

