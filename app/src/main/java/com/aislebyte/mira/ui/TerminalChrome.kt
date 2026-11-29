package com.aislebyte.mira.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.appearance.FontChoice
import kotlinx.coroutines.delay

internal val TERMINAL_SPINNER_FRAMES = listOf("⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏")

internal fun terminalFontFamily(settings: AppearanceSettings): FontFamily =
    if (settings.terminalChat && settings.font != FontChoice.SERIF) FontFamily.Monospace
    else when (settings.font) {
        FontChoice.SANS -> FontFamily.SansSerif
        FontChoice.SERIF -> FontFamily.Serif
        FontChoice.MONO -> FontFamily.Monospace
    }

internal fun terminalSpinnerFrame(tick: Int, reducedMotion: Boolean): String =
    if (reducedMotion) "⋯" else TERMINAL_SPINNER_FRAMES[Math.floorMod(tick, TERMINAL_SPINNER_FRAMES.size)]

@Composable
internal fun TerminalSpinner(
    reducedMotion: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    var tick by remember(reducedMotion) { mutableIntStateOf(0) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        while (true) {
            delay(90)
            tick = (tick + 1) % TERMINAL_SPINNER_FRAMES.size
        }
    }
    Text(
        text = terminalSpinnerFrame(tick, reducedMotion),
        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
        color = color,
        modifier = modifier.clearAndSetSemantics {},
    )
}
