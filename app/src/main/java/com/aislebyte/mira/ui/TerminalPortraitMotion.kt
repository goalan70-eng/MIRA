package com.aislebyte.mira.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect

@Composable
internal fun Modifier.terminalScan(enabled: Boolean, accent: Color): Modifier {
    if (!enabled) return this
    val sweep = rememberInfiniteTransition(label = "terminal scan").animateFloat(
        0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "scan position",
    )
    return drawWithContent {
        drawContent()
        val line = size.height / PORTRAIT_GRID
        val top = sweep.value * (size.height + line) - line
        clipRect {
            drawRect(accent.copy(alpha = .26f), Offset(0f, top), Size(size.width, line))
        }
    }
}
