package com.aislebyte.mira.ui

import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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

/** Dissolves the pinned portrait's edges into the terminal background and shows it through scanlines. */
internal fun Modifier.terminalBlend(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val line = 1.dp.toPx()
        val scanColor = Color.Black.copy(alpha = .32f)
        val horizontalFade = Brush.horizontalGradient(0f to Color.Transparent, .2f to Color.Black, .8f to Color.Black, 1f to Color.Transparent)
        val verticalFade = Brush.verticalGradient(0f to Color.Transparent, .14f to Color.Black, .72f to Color.Black, 1f to Color.Transparent)
        onDrawWithContent {
            drawContent()
            var top = 0f
            while (top < size.height) {
                drawRect(scanColor, Offset(0f, top), Size(size.width, line), blendMode = BlendMode.DstOut)
                top += line * 3
            }
            drawRect(horizontalFade, blendMode = BlendMode.DstIn)
            drawRect(verticalFade, blendMode = BlendMode.DstIn)
        }
    }
