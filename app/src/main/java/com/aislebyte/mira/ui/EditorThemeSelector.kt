package com.aislebyte.mira.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.aislebyte.mira.appearance.*

private fun themeName(theme: EditorTheme?, t: MiraCopy): String = when (theme) {
    null -> t("내 색상", "My colors")
    EditorTheme.DARK_MODERN -> t("모던 다크", "Modern Dark")
    EditorTheme.LIGHT_MODERN -> t("모던 라이트", "Modern Light")
    EditorTheme.MIDNIGHT -> t("미드나이트 바이올렛", "Midnight Violet")
    EditorTheme.TERMINAL_GREEN -> t("터미널 그린", "Terminal Green")
    EditorTheme.HIGH_CONTRAST -> t("고대비 블랙", "High Contrast Black")
}

@Composable
internal fun EditorThemeSelector(settings: AppearanceSettings, t: MiraCopy, apply: (EditorTheme?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val current = remember(settings.editorTheme, settings.backgroundHex, settings.terminalChat) { AppearancePolicy.colors(settings) }
    Surface(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag("open_editor_themes"),
        shape = RoundedCornerShape(8.dp), color = MiraPalette.Panel, border = BorderStroke(1.dp, MiraPalette.Line)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("색 테마", "Color theme"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(themeName(settings.editorTheme, t), style = MaterialTheme.typography.labelLarge, color = MiraPalette.Sage)
                Icon(MiraIcons.Chevron, null, Modifier.padding(start = 6.dp).size(16.dp))
            }
            TerminalThemeSample(current, t, Modifier.testTag("appearance_preview"))
        }
    }
    if (open) {
        var candidate by rememberSaveable { mutableStateOf(settings.editorTheme) }
        val preview = remember(candidate, settings.backgroundHex, settings.terminalChat) { AppearancePolicy.colors(settings.copy(editorTheme = candidate)) }
        AlertDialog(onDismissRequest = { open = false }, title = { Text(t("색 테마 선택", "Select color theme")) },
            text = {
                BoxWithConstraints {
                    // On short screens or with large text, let the whole picker scroll.
                    val pinSample = maxHeight >= (320 * LocalDensity.current.fontScale * settings.fontSizePercent / 100f).dp
                    val scroll = rememberScrollState()
                    Column(Modifier.fillMaxWidth().then(if (pinSample) Modifier else Modifier.verticalScroll(scroll))) {
                        TerminalThemeSample(preview, t, Modifier.testTag("candidate_preview"))
                        Spacer(Modifier.height(8.dp))
                        Column(Modifier.then(if (pinSample) Modifier.weight(1f, fill = false).verticalScroll(scroll) else Modifier).selectableGroup()) {
                            (listOf(null) + EditorTheme.entries).forEach { option ->
                                val colors = option?.colors ?: remember(settings.backgroundHex) { AppearancePolicy.colors(settings.copy(editorTheme = null)) }
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .selectable(selected = candidate == option, role = Role.RadioButton, onClick = { candidate = option })
                                    .testTag("editor_theme_${option?.name ?: "CUSTOM"}").padding(horizontal = 4.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(Modifier.border(1.dp, MiraPalette.Line).padding(2.dp)) {
                                        listOf(colors.background, colors.sage, colors.lavender).forEach {
                                            Spacer(Modifier.size(width = 9.dp, height = 18.dp).background(Color(it)))
                                        }
                                    }
                                    Text(themeName(option, t), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    if (candidate == option) Icon(MiraIcons.Check, null, Modifier.size(18.dp), tint = MiraPalette.Sage)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ apply(candidate); open = false }, modifier = Modifier.testTag("apply_editor_theme")) { Text(t("적용", "Apply")) } },
            dismissButton = { TextButton({ open = false }, modifier = Modifier.testTag("cancel_editor_theme")) { Text(t("취소", "Cancel")) } })
    }
}

@Composable
private fun TerminalThemeSample(colors: AppearanceColors, t: MiraCopy, modifier: Modifier) {
    val mono = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace)
    val monoBody = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
    val shape = RoundedCornerShape(2.dp)
    Column(modifier.fillMaxWidth().background(Color(colors.background), shape).border(1.dp, Color(colors.line), shape)
        .padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(t("나 ›", "You ›"), style = mono, color = Color(colors.muted))
        Text(t("오늘 일정을 정리해 줘.", "Help me plan my day."), style = monoBody, color = Color(colors.text))
        Text("MIRA ›", style = mono, color = Color(colors.sage))
        Text(t("어떤 일부터 시작할까요?", "What would you like to start with?"), style = monoBody, color = Color(colors.text))
    }
}
