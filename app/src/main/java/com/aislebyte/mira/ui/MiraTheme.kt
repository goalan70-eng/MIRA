package com.aislebyte.mira.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowInsetsController
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aislebyte.core.Stage
import com.aislebyte.mira.appearance.*

internal val LocalAppearanceSettings = staticCompositionLocalOf { AppearanceSettings() }
private val LocalMiraColors = staticCompositionLocalOf { AppearancePolicy.colors(AppearanceSettings()) }

internal object MiraPalette {
    val Ink: Color @Composable get() = Color(LocalMiraColors.current.background)
    val Panel: Color @Composable get() = Color(LocalMiraColors.current.panel)
    val Elevated: Color @Composable get() = Color(LocalMiraColors.current.elevated)
    val Text: Color @Composable get() = Color(LocalMiraColors.current.text)
    val Muted: Color @Composable get() = Color(LocalMiraColors.current.muted)
    val Line: Color @Composable get() = Color(LocalMiraColors.current.line)
    val Sage: Color @Composable get() = Color(LocalMiraColors.current.sage)
    val Lavender: Color @Composable get() = Color(LocalMiraColors.current.lavender)
    val Rose: Color @Composable get() = Color(LocalMiraColors.current.rose)
    val UserBubble: Color @Composable get() = Color(LocalMiraColors.current.userBubble)
    val Dark: Boolean @Composable get() = LocalMiraColors.current.dark
    val Card: Color @Composable get() = if (Dark) Panel else Ink
    @Composable fun accent(stage: Stage) = when (stage) {
        Stage.ASSISTANT -> Sage
        Stage.COMPANION -> Lavender
        Stage.OBSESSION -> Rose
    }
    @Composable fun switchColors() = SwitchDefaults.colors(
        checkedThumbColor = Ink,
        checkedTrackColor = Sage,
        uncheckedThumbColor = Muted,
        uncheckedTrackColor = Elevated,
        uncheckedBorderColor = Line,
    )
}

private fun Context.activity(): Activity? {
    var current = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

@Composable
internal fun MiraTheme(appearance: AppearanceSettings = AppearanceSettings(), content: @Composable () -> Unit) {
    val settings = appearance.normalized()
    val p = remember(settings.backgroundHex, settings.editorTheme, settings.terminalChat) { AppearancePolicy.colors(settings) }
    val scale = settings.fontSizePercent / 100f
    val family = when (settings.font) { FontChoice.SANS -> FontFamily.SansSerif; FontChoice.SERIF -> FontFamily.Serif; FontChoice.MONO -> FontFamily.Monospace }
    val context = LocalContext.current
    SideEffect {
        val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        context.activity()?.window?.insetsController?.setSystemBarsAppearance(if (p.dark) 0 else flags, flags)
    }
    fun style(size: Int, height: Int, weight: FontWeight = FontWeight.Normal, spacing: Float = 0f) = TextStyle(fontFamily = family, fontWeight = weight, fontSize = (size * scale).sp, lineHeight = (height * scale).sp, letterSpacing = spacing.sp)
    val scheme = (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
        primary = Color(p.sage), onPrimary = Color(p.background), primaryContainer = Color(p.elevated), onPrimaryContainer = Color(p.text),
        secondary = Color(p.lavender), onSecondary = Color(p.background), secondaryContainer = Color(p.elevated), onSecondaryContainer = Color(p.text),
        background = Color(p.background), onBackground = Color(p.text), surface = Color(p.panel), onSurface = Color(p.text),
        surfaceVariant = Color(p.elevated), onSurfaceVariant = Color(p.muted), outline = Color(p.line), outlineVariant = Color(p.line),
        error = Color(p.rose), onError = Color(p.background), surfaceContainerLowest = Color(p.background),
        surfaceContainerLow = Color(p.panel), surfaceContainer = Color(p.panel), surfaceContainerHigh = Color(p.elevated), surfaceContainerHighest = Color(p.elevated),
        inverseSurface = Color(p.text), inverseOnSurface = Color(p.background),
    )
    CompositionLocalProvider(LocalMiraColors provides p, LocalAppearanceSettings provides settings) {
        MaterialTheme(colorScheme = scheme, typography = Typography(
            displayLarge = style(57, 64), displayMedium = style(45, 52), displaySmall = style(36, 44),
            headlineMedium = style(28, 36), headlineSmall = style(24, 32, FontWeight.SemiBold), titleSmall = style(14, 20, FontWeight.Medium),
            headlineLarge = style(29, 39, FontWeight.SemiBold, -.7f), titleLarge = style(23, 31, FontWeight.SemiBold, -.4f),
            titleMedium = style(17, 25, FontWeight.Medium), bodyLarge = style(16, 25), bodyMedium = style(14, 22), bodySmall = style(12, 18),
            labelLarge = style(13, 19, FontWeight.Medium), labelMedium = style(11, 16, FontWeight.Medium, .4f), labelSmall = style(10, 15, spacing = .6f),
        )) { CompositionLocalProvider(LocalContentColor provides Color(p.text), content = content) }
    }
}
