package com.aislebyte.mira.ui

import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

internal data class ScreenshotBounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val hasArea: Boolean get() = left < right && top < bottom
}

internal data class ScreenshotTextWord(val text: String, val bounds: ScreenshotBounds?)

internal data class ScreenshotTextLine(
    val text: String,
    val bounds: ScreenshotBounds?,
    val words: List<ScreenshotTextWord> = emptyList(),
    val blockIndex: Int = 0,
)

internal sealed interface ScreenshotLabelMatch {
    data class Found(val bounds: ScreenshotBounds) : ScreenshotLabelMatch
    data object NoMatch : ScreenshotLabelMatch
    data object Ambiguous : ScreenshotLabelMatch
}

private val labelSeparators = Regex("[\\p{P}\\p{Z}\\s]+")
private val spacesWithinHangul = Regex("(?<=[가-힣]) (?=[가-힣])")

private fun normalizeScreenshotLabel(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .replace(labelSeparators, " ")
        .trim()
        .replace(spacesWithinHangul, "")

internal fun locateScreenshotLabel(
    lines: List<ScreenshotTextLine>,
    alternatives: List<String>
): ScreenshotLabelMatch {
    val allowed = alternatives.map(::normalizeScreenshotLabel).filter(String::isNotEmpty).toSet()
    val matches = lines.filter { normalizeScreenshotLabel(it.text) in allowed }
    if (matches.size > 1) return ScreenshotLabelMatch.Ambiguous
    val bounds = matches.singleOrNull()?.bounds?.takeIf(ScreenshotBounds::hasArea)
    return bounds?.let(ScreenshotLabelMatch::Found) ?: ScreenshotLabelMatch.NoMatch
}

internal fun screenshotBoundsInPreview(
    bounds: ScreenshotBounds,
    imageWidth: Int,
    imageHeight: Int,
    viewWidth: Int,
    viewHeight: Int
): ScreenshotBounds? {
    if (imageWidth <= 0 || imageHeight <= 0 || viewWidth <= 0 || viewHeight <= 0) return null

    // Match Image's ContentScale.Fit and center alignment, including rounding of the alignment size.
    val scale = minOf(viewWidth.toFloat() / imageWidth, viewHeight.toFloat() / imageHeight)
    val left = ((viewWidth - (imageWidth * scale).roundToInt()) / 2f).roundToInt()
    val top = ((viewHeight - (imageHeight * scale).roundToInt()) / 2f).roundToInt()
    return ScreenshotBounds(
        left + bounds.left.coerceIn(0f, imageWidth.toFloat()) * scale,
        top + bounds.top.coerceIn(0f, imageHeight.toFloat()) * scale,
        left + bounds.right.coerceIn(0f, imageWidth.toFloat()) * scale,
        top + bounds.bottom.coerceIn(0f, imageHeight.toFloat()) * scale
    ).takeIf(ScreenshotBounds::hasArea)
}
