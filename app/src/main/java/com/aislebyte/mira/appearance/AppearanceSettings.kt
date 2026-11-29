package com.aislebyte.mira.appearance

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

enum class FontChoice { SANS, SERIF, MONO }

enum class BackgroundPreset(val hex: String) {
    INK("#0C1018"), NAVY("#111D32"), FOREST("#10251F"), PLUM("#271D30"), CREAM("#F5F0E7"), WHITE("#FAFAFA")
}

data class AppearanceSettings(val font: FontChoice = FontChoice.SANS, val fontSizePercent: Int = 100, val backgroundHex: String = BackgroundPreset.INK.hex, val reduceMotion: Boolean = false, val editorTheme: EditorTheme? = null, val terminalChat: Boolean = true) {
    fun normalized() = copy(fontSizePercent = fontSizePercent.coerceIn(90, 140), backgroundHex = AppearancePolicy.normalizeHex(backgroundHex) ?: BackgroundPreset.INK.hex)
}

/** Coordinated font/background pairs. Keep the user's reading size when applying a style. */
enum class AppearanceStyle(val font: FontChoice, val backgroundHex: String) {
    CLASSIC(FontChoice.SANS, BackgroundPreset.INK.hex),
    PAPER(FontChoice.SERIF, BackgroundPreset.CREAM.hex),
    SAGE(FontChoice.SANS, "#E9EFE9"),
    NIGHT(FontChoice.SANS, BackgroundPreset.NAVY.hex);

    fun applyTo(current: AppearanceSettings) = current.copy(font = font, backgroundHex = backgroundHex, editorTheme = null)
    fun matches(current: AppearanceSettings) = current.editorTheme == null && current.font == font && AppearancePolicy.normalizeHex(current.backgroundHex) == backgroundHex
}

data class AppearanceColors(
    val background: Int, val panel: Int, val elevated: Int, val text: Int, val muted: Int,
    val line: Int, val sage: Int, val lavender: Int, val rose: Int, val userBubble: Int, val dark: Boolean,
)

/** Pure color policy: opaque backgrounds only, with foregrounds fitted to all text-bearing surfaces. */
object AppearancePolicy {
    fun normalizeHex(input: String): String? {
        val hex = input.trim().removePrefix("#")
        return if (hex.matches(Regex("[0-9a-fA-F]{6}"))) "#${hex.uppercase()}" else null
    }
    fun argb(hex: String): Int = (0xff shl 24) or hex.removePrefix("#").toInt(16)
    private fun rgb(value: Int) = (0xff shl 24) or value
    fun luminance(color: Int): Double {
        fun channel(shift: Int): Double {
            val c = ((color ushr shift) and 255) / 255.0
            return if (c <= .04045) c / 12.92 else ((c + .055) / 1.055).pow(2.4)
        }
        return .2126 * channel(16) + .7152 * channel(8) + .0722 * channel(0)
    }
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (max(la, lb) + .05) / (min(la, lb) + .05)
    }
    private fun mix(a: Int, b: Int, fraction: Double): Int {
        fun channel(shift: Int): Int = ((((a ushr shift) and 255) * (1 - fraction) + ((b ushr shift) and 255) * fraction).roundToInt().coerceIn(0, 255))
        return rgb((channel(16) shl 16) or (channel(8) shl 8) or channel(0))
    }
    fun colors(settings: AppearanceSettings): AppearanceColors {
        settings.editorTheme?.let { return it.colors }
        val bg = argb(settings.normalized().backgroundHex)
        if (bg == rgb(0x0C1018)) {
            return run {
                AppearanceColors(
                    background = rgb(0x0A0E0B),
                    panel = rgb(0x111713),
                    elevated = rgb(0x161F19),
                    text = rgb(0xDCFCE7),
                    muted = rgb(0x8FB89B),
                    line = rgb(0x25382B),
                    sage = rgb(0x4ADE80),
                    lavender = rgb(0x5EEAD4),
                    rose = rgb(0xFDA4AF),
                    userBubble = rgb(0x141D17),
                    dark = true,
                )
            }
        }
        val preferred = listOf(rgb(0xF5F5F0), rgb(0x111820)).maxBy { contrast(it, bg) }
        val fg = if (contrast(preferred, bg) >= 4.5) preferred else listOf(rgb(0xFFFFFF), rgb(0x000000)).maxBy { contrast(it, bg) }
        fun surface(toward: Int, amount: Double): Int {
            for (step in 10 downTo 0) {
                val color = mix(bg, toward, amount * step / 10)
                if (contrast(fg, color) >= 4.5) return color
            }
            return bg
        }
        val panel = surface(fg, .045); val elevated = surface(fg, .085)
        val bubble = surface(rgb(0x84A993), .16)
        val surfaces = listOf(bg, panel, elevated, bubble)
        fun readable(preferredColor: Int): Int {
            for (step in 0..100) {
                val c = mix(preferredColor, fg, step / 100.0)
                if (surfaces.all { contrast(c, it) >= 4.5 }) return c
            }
            return fg
        }
        return AppearanceColors(bg, panel, elevated, fg, readable(mix(fg, bg, .28)), mix(bg, fg, .24),
            readable(rgb(0xC3DED1)), readable(rgb(0xC8BEED)), readable(rgb(0xE8B4C6)), bubble, luminance(fg) > luminance(bg))
    }
}
